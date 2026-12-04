package com.realworldmagic.core.measure

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** 3D vector. Units are whatever the caller uses (ARCore: meters). */
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Double) = Vec3(x * s, y * s, z * s)
    operator fun div(s: Double) = Vec3(x / s, y / s, z / s)
    operator fun unaryMinus() = Vec3(-x, -y, -z)
    infix fun dot(o: Vec3): Double = x * o.x + y * o.y + z * o.z
    infix fun cross(o: Vec3) = Vec3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length: Double get() = sqrt(x * x + y * y + z * z)
    val lengthSquared: Double get() = x * x + y * y + z * z
    fun normalized(): Vec3 {
        val l = length
        require(l > 0.0) { "cannot normalize zero vector" }
        return this / l
    }
    fun distanceTo(o: Vec3): Double = (this - o).length
    fun toArray(): DoubleArray = doubleArrayOf(x, y, z)

    companion object {
        val ZERO = Vec3(0.0, 0.0, 0.0)
        val X = Vec3(1.0, 0.0, 0.0)
        val Y = Vec3(0.0, 1.0, 0.0)
        val Z = Vec3(0.0, 0.0, 1.0)
        fun of(a: FloatArray, offset: Int = 0) = Vec3(a[offset].toDouble(), a[offset + 1].toDouble(), a[offset + 2].toDouble())
        fun of(a: DoubleArray, offset: Int = 0) = Vec3(a[offset], a[offset + 1], a[offset + 2])
    }
}

/** Unit quaternion (x, y, z, w) – same component order as ARCore's `Pose.getRotationQuaternion`. */
data class Quaternion(val x: Double, val y: Double, val z: Double, val w: Double) {
    operator fun times(q: Quaternion) = Quaternion(
        w * q.x + x * q.w + y * q.z - z * q.y,
        w * q.y - x * q.z + y * q.w + z * q.x,
        w * q.z + x * q.y - y * q.x + z * q.w,
        w * q.w - x * q.x - y * q.y - z * q.z,
    )
    fun conjugate() = Quaternion(-x, -y, -z, w)
    fun normalized(): Quaternion {
        val n = sqrt(x * x + y * y + z * z + w * w)
        return Quaternion(x / n, y / n, z / n, w / n)
    }
    fun rotate(v: Vec3): Vec3 {
        val u = Vec3(x, y, z)
        val t = (u cross v) * 2.0
        return v + t * w + (u cross t)
    }

    companion object {
        val IDENTITY = Quaternion(0.0, 0.0, 0.0, 1.0)
        fun fromAxisAngle(axis: Vec3, angleRad: Double): Quaternion {
            val a = axis.normalized()
            val s = sin(angleRad / 2)
            return Quaternion(a.x * s, a.y * s, a.z * s, cos(angleRad / 2))
        }
    }
}

/** Rigid transform local->world, like ARCore's Pose: world = rotation * local + translation. */
data class Pose(val translation: Vec3, val rotation: Quaternion = Quaternion.IDENTITY) {
    fun transformPoint(local: Vec3): Vec3 = rotation.rotate(local) + translation
    fun inverseTransformPoint(world: Vec3): Vec3 = rotation.conjugate().rotate(world - translation)
    fun inverse(): Pose {
        val inv = rotation.conjugate()
        return Pose(-inv.rotate(translation), inv)
    }
    operator fun times(o: Pose) = Pose(transformPoint(o.translation), (rotation * o.rotation).normalized())

    companion object {
        val IDENTITY = Pose(Vec3.ZERO)
        /** From ARCore `pose.translation` (3) and `pose.rotationQuaternion` (x,y,z,w). */
        fun of(translation: FloatArray, rotationXyzw: FloatArray) = Pose(
            Vec3.of(translation),
            Quaternion(
                rotationXyzw[0].toDouble(), rotationXyzw[1].toDouble(),
                rotationXyzw[2].toDouble(), rotationXyzw[3].toDouble(),
            ),
        )
    }
}

/** Measurements between 3D points (e.g. ARCore hit-test poses). */
object Measure3D {
    fun distance(a: Vec3, b: Vec3): Length = Length(a.distanceTo(b))

    fun polylineLength(points: List<Vec3>, closed: Boolean = false): Length {
        if (points.size < 2) return Length.ZERO
        var s = 0.0
        for (i in 0 until points.size - 1) s += points[i].distanceTo(points[i + 1])
        if (closed && points.size > 2) s += points.last().distanceTo(points.first())
        return Length(s)
    }

    /** Newell's method: non-normalized normal whose length is 2x the (planar) polygon area. */
    fun newellNormal(points: List<Vec3>): Vec3 {
        var nx = 0.0; var ny = 0.0; var nz = 0.0
        for (i in points.indices) {
            val c = points[i]
            val n = points[(i + 1) % points.size]
            nx += (c.y - n.y) * (c.z + n.z)
            ny += (c.z - n.z) * (c.x + n.x)
            nz += (c.x - n.x) * (c.y + n.y)
        }
        return Vec3(nx, ny, nz)
    }

    /** Area of a (near-)planar 3D polygon, in squared input units. */
    fun polygonArea(points: List<Vec3>): Double =
        if (points.size < 3) 0.0 else newellNormal(points).length / 2.0

    /** Area for points in meters. */
    fun polygonAreaM2(points: List<Vec3>): Area = Area(polygonArea(points))

    /** Max distance of any vertex from the best-fit (Newell) plane through the centroid; 0 if degenerate. */
    fun planarityError(points: List<Vec3>): Double {
        if (points.size < 4) return 0.0
        val n = newellNormal(points)
        if (n.length < 1e-15) return 0.0
        val un = n.normalized()
        val c = points.fold(Vec3.ZERO) { acc, p -> acc + p } / points.size.toDouble()
        return points.maxOf { abs((it - c) dot un) }
    }

    /** Vertical (along [up]) and horizontal components of the a->b span. */
    fun verticalAndHorizontal(a: Vec3, b: Vec3, up: Vec3 = Vec3.Y): Pair<Length, Length> {
        val u = up.normalized()
        val d = b - a
        val v = d dot u
        val h = (d - u * v).length
        return Length(abs(v)) to Length(h)
    }
}

data class Segment(val from: Vec3, val to: Vec3) {
    val length: Length get() = Length(from.distanceTo(to))
}

/**
 * Editable tap-to-measure session (points in meters). Every mutating call is undoable.
 * Snapshot-based history, bounded by [maxHistory].
 */
class MeasurementSession(private val maxHistory: Int = 100) {
    private data class State(val points: List<Vec3>, val closed: Boolean)

    private var state = State(emptyList(), false)
    private val undoStack = ArrayDeque<State>()
    private val redoStack = ArrayDeque<State>()

    val points: List<Vec3> get() = state.points
    val isClosed: Boolean get() = state.closed
    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    val segments: List<Segment>
        get() {
            val p = state.points
            if (p.size < 2) return emptyList()
            val out = ArrayList<Segment>(p.size)
            for (i in 0 until p.size - 1) out += Segment(p[i], p[i + 1])
            if (state.closed && p.size >= 3) out += Segment(p.last(), p.first())
            return out
        }

    val totalLength: Length get() = Measure3D.polylineLength(state.points, closed = state.closed)

    /** Area of the closed polygon, or null if the shape isn't closed / has fewer than 3 points. */
    val area: Area? get() = if (state.closed && state.points.size >= 3) Measure3D.polygonAreaM2(state.points) else null

    fun addPoint(p: Vec3) = mutate(state.copy(points = state.points + p))

    fun movePoint(index: Int, p: Vec3) {
        require(index in state.points.indices) { "index $index out of range" }
        mutate(state.copy(points = state.points.toMutableList().also { it[index] = p }))
    }

    fun removePoint(index: Int) {
        require(index in state.points.indices) { "index $index out of range" }
        val pts = state.points.toMutableList().also { it.removeAt(index) }
        mutate(State(pts, state.closed && pts.size >= 3))
    }

    /** Closes the shape (needs >= 3 points). Returns false if not possible. */
    fun close(): Boolean {
        if (state.points.size < 3 || state.closed) return false
        mutate(state.copy(closed = true))
        return true
    }

    fun reopen(): Boolean {
        if (!state.closed) return false
        mutate(state.copy(closed = false))
        return true
    }

    fun clear() {
        if (state.points.isEmpty() && !state.closed) return
        mutate(State(emptyList(), false))
    }

    fun undo(): Boolean {
        val prev = undoStack.removeLastOrNull() ?: return false
        redoStack.addLast(state)
        state = prev
        return true
    }

    fun redo(): Boolean {
        val next = redoStack.removeLastOrNull() ?: return false
        undoStack.addLast(state)
        state = next
        return true
    }

    private fun mutate(next: State) {
        undoStack.addLast(state)
        while (undoStack.size > maxHistory) undoStack.removeFirst()
        redoStack.clear()
        state = next
    }
}
