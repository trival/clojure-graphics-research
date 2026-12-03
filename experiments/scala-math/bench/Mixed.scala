package bench

// Workloads on Vec3Tuple and StructRef/StructArray, plus the per-frame scene
// workloads. Linking these next to ClassOps.scala makes the shared ops traits
// polymorphic, as in a program that uses more than one representation.

import scala.scalajs.js
import scala.scalajs.js.annotation.*
import scala.scalajs.js.typedarray.*

import trivalibs.bufferdata.*
import trivalibs.bufferdata.math.given
import trivalibs.bufferdata.math.{Vec3Buffer, Vec3dBuffer}
import trivalibs.graphics.buffers.{*, given}
import trivalibs.graphics.math.cpu.{*, given}
import trivalibs.graphics.scene.PerspectiveCamera
import trivalibs.graphics.shader.{*, given}
import trivalibs.utils.numbers.NumExt.given

private val ta: Vec3Tuple = (1.0, 2.0, 3.0)
private val tb: Vec3Tuple = (3.0, 2.0, 1.0)
private lazy val t3s = mkArr[Vec3Tuple](i => (i * 0.5, i * 0.25, 1.0))

/** Operators on Vec3Tuple (scala.Tuple3). */
@JSExportTopLevel("mixTuple", moduleID = "bench")
def mixTuple(n: Int): Double =
  val a = ta
  val b = tb
  var acc = 0.0
  var i = 0
  while i < n do
    val t = i * 1e-7
    val r = a * (1.0 - t) + b * t
    acc += r.x
    i += 1
  acc

/** In-place library API on StructRef[Vec3Buffer] (F32, DataView). */
@JSExportTopLevel("mixStructF32", moduleID = "bench")
def mixStructF32(n: Int): Double =
  val a = struct[Vec3Buffer]()
  val b = struct[Vec3Buffer]()
  val out = struct[Vec3Buffer]()
  val tmp = struct[Vec3Buffer]()
  a := ca
  b := cb
  var acc = 0.0
  var i = 0
  while i < n do
    val t = i * 1e-7
    a.mulTo(out, 1.0 - t)
    b.mulTo(tmp, t)
    out += tmp
    acc += out.x
    i += 1
  acc

/** In-place library API on StructRef[Vec3dBuffer] (F64, DataView). */
@JSExportTopLevel("mixStructF64", moduleID = "bench")
def mixStructF64(n: Int): Double =
  val a = struct[Vec3dBuffer]()
  val b = struct[Vec3dBuffer]()
  val out = struct[Vec3dBuffer]()
  val tmp = struct[Vec3dBuffer]()
  a := ca
  b := cb
  var acc = 0.0
  var i = 0
  while i < n do
    val t = i * 1e-7
    a.mulTo(out, 1.0 - t)
    b.mulTo(tmp, t)
    out += tmp
    acc += out.x
    i += 1
  acc

/** Componentwise accessors on StructRef[Vec3dBuffer]: what `#cpu` emits, on
  * DataView storage.
  */
@JSExportTopLevel("mixStructF64Hand", moduleID = "bench")
def mixStructF64Hand(n: Int): Double =
  val a = struct[Vec3dBuffer]()
  val b = struct[Vec3dBuffer]()
  val out = struct[Vec3dBuffer]()
  a := ca
  b := cb
  var acc = 0.0
  var i = 0
  while i < n do
    val t = i * 1e-7
    val s = 1.0 - t
    out.x = a.x * s + b.x * t
    out.y = a.y * s + b.y * t
    out.z = a.z * s + b.z * t
    acc += out.x
    i += 1
  acc

private type Particle = (Vec3Buffer, Vec3Buffer)
private type ParticleD = (Vec3dBuffer, Vec3dBuffer)

/** Packed StructArray of (pos, vel) F32, in-place library API. */
@JSExportTopLevel("partStructF32", moduleID = "bench")
def partStructF32(n: Int): Double =
  val arr = StructArray.allocate[Particle](np)
  var i = 0
  while i < np do
    val p = arr(i)
    initPos(i, (x, y, z) => p.set0((x.toFloat, y.toFloat, z.toFloat)))
    initVel(i, (x, y, z) => p.set1((x.toFloat, y.toFloat, z.toFloat)))
    i += 1
  val gdt = struct[Vec3Buffer]()
  gdt := gravity * dt
  val tmp = struct[Vec3Buffer]()
  frames(n): i =>
    val pos = arr(i)(0)
    val vel = arr(i)(1)
    vel += gdt
    vel *= damping
    vel.mulTo(tmp, dt)
    pos += tmp
  (arr(0)(0).y: Double)

private type ParticleAttribs = (pos: Vec3, vel: Vec3)

private def particleVerts(): VertexArray[ParticleAttribs] =
  val a = VertexArray.allocate[ParticleAttribs](np)
  var i = 0
  while i < np do
    val v = a(i)
    initPos(i, (x, y, z) => v.set0(x, y, z))
    initVel(i, (x, y, z) => v.set1(x, y, z))
    i += 1
  a

private inline def passes(n: Int)(inline pass: => Unit): Unit =
  val fs = n / np
  var f = 0
  while f < fs do
    pass
    f += 1

/** The core's GPU layout today: `VertexArray` (F32Array), field refs,
  * operators in place.
  */
@JSExportTopLevel("partVertexArrayOps", moduleID = "bench")
def partVertexArrayOps(n: Int): Double =
  val verts = particleVerts()
  val gdt = gravity * dt
  passes(n):
    for p <- verts do
      val vel = p(1)
      vel += gdt
      vel *= damping
      p(0) += vel * dt
  verts(0)(0).y

/** As above, the velocity computed once and written once. */
@JSExportTopLevel("partVertexArrayOnce", moduleID = "bench")
def partVertexArrayOnce(n: Int): Double =
  val verts = particleVerts()
  val gdt = gravity * dt
  passes(n):
    for p <- verts do
      val vel = (p(1) + gdt) * damping
      p(1) := vel
      p(0) += vel * dt
  verts(0)(0).y

/** The same layout by hand through the `F32Array` facade (no `Math.fround`). */
@JSExportTopLevel("partF32ArrayHand", moduleID = "bench")
def partF32ArrayHand(n: Int): Double =
  val verts = particleVerts()
  val a = verts.data
  frames(n): i =>
    val o = i * 6
    val vx = a(o + 3) * damping
    val vy = (a(o + 4) + -9.81 * dt) * damping
    val vz = a(o + 5) * damping
    a(o + 3) = vx
    a(o + 4) = vy
    a(o + 5) = vz
    a(o) = a(o) + vx * dt
    a(o + 1) = a(o + 1) + vy * dt
    a(o + 2) = a(o + 2) + vz * dt
  a(1)

/** Packed StructArray of (pos, vel) F64, in-place library API. */
@JSExportTopLevel("partStructF64", moduleID = "bench")
def partStructF64(n: Int): Double =
  val arr = StructArray.allocate[ParticleD](np)
  var i = 0
  while i < np do
    val p = arr(i)
    initPos(i, (x, y, z) => p.set0((x, y, z)))
    initVel(i, (x, y, z) => p.set1((x, y, z)))
    i += 1
  val gdt = struct[Vec3dBuffer]()
  gdt := gravity * dt
  val tmp = struct[Vec3dBuffer]()
  frames(n): i =>
    val pos = arr(i)(0)
    val vel = arr(i)(1)
    vel += gdt
    vel *= damping
    vel.mulTo(tmp, dt)
    pos += tmp
  arr(0)(0).y

/** Same packed F32 layout through a raw DataView, componentwise: separates
  * DataView cost from StructRef's wrapper objects.
  */
@JSExportTopLevel("partDataViewF32", moduleID = "bench")
def partDataViewF32(n: Int): Double =
  val dv = new DataView(new ArrayBuffer(np * 24))
  inline def g(o: Int): Double = dv.getFloat32(o, true)
  inline def s(o: Int, v: Double): Unit = dv.setFloat32(o, v.toFloat, true)
  var i = 0
  while i < np do
    initPos(i, (x, y, z) => { s(i * 24, x); s(i * 24 + 4, y); s(i * 24 + 8, z) })
    initVel(i, (x, y, z) => { s(i * 24 + 12, x); s(i * 24 + 16, y); s(i * 24 + 20, z) })
    i += 1
  frames(n): i =>
    val o = i * 24
    s(o + 16, g(o + 16) + -9.81 * dt)
    s(o + 12, g(o + 12) * damping)
    s(o + 16, g(o + 16) * damping)
    s(o + 20, g(o + 20) * damping)
    s(o, g(o) + g(o + 12) * dt)
    s(o + 4, g(o + 4) + g(o + 16) * dt)
    s(o + 8, g(o + 8) + g(o + 20) * dt)
  g(4)


@JSExportTopLevel("comboT3AddT3", moduleID = "bench")
def comboT3AddT3(n: Int): Double =
  val a = t3s
  combo(n)(k => (a(k) + a((k + 1) & (nops - 1))).x)

// =============================================================== sway
// rooms/canvases `animate`: per painting, a TRS model matrix from a swayed
// position, written to its uniform buffer, plus a Vec4 shadow rect. ns per
// painting. The uniform write is `F32Type.writeUniform` into an `F32Array`,
// what `BufferBinding.set` does before its `writeBuffer` (at 76ba5f1 it was
// `:=` on a StructRef[Mat4Buffer], DataView F32).

private val up = Vec3(0.0, 1.0, 0.0)
private inline val nobj = 64

private final class Painting(
    val basePos: Vec3,
    val rotY: Double,
    val baseRect: Vec4,
    val model: F32Array,
    val shadowRect: F32Array,
)

private def paintings(): js.Array[Painting] =
  val a = js.Array[Painting]()
  var i = 0
  while i < nobj do
    a.push(
      Painting(
        Vec3(i * 1.5, 1.6, -4.0),
        i * 0.3,
        Vec4(0.1, 0.2, 0.3, 0.4),
        new F32Array(16),
        new F32Array(4),
      ),
    )
    i += 1
  a

/** As written in Canvases.scala: Mat4/Quat/Vec3/Vec4 temporaries, then the
  * uniform write.
  */
@JSExportTopLevel("swayOps", moduleID = "bench")
def swayOps(n: Int): Double =
  val ps = paintings()
  val u = up
  var acc = 0.0
  var i = 0
  while i < n do
    val pt = ps(i & (nobj - 1))
    val s = 0.05 * (i * 1e-4 + pt.rotY).sin
    F32Type[Mat4].writeUniform(
      pt.model,
      0,
      Mat4.fromTranslationRotationScale(
        pt.basePos + u * s,
        Quat.fromRotationY(pt.rotY),
        Vec3(1.0, 1.0, 1.0),
      ),
    )
    F32Type[Vec4].writeUniform(
      pt.shadowRect,
      0,
      Vec4(
        pt.baseRect.x,
        pt.baseRect.y - s / 3.0,
        pt.baseRect.z,
        pt.baseRect.w,
      ),
    )
    acc += pt.model(13)
    i += 1
  acc

/** Same result, composed into a Float32Array without temporaries (what a
  * scalarizing `#cpu`-style form would emit for this code).
  */
@JSExportTopLevel("swayHandF32", moduleID = "bench")
def swayHandF32(n: Int): Double =
  val ps = paintings()
  val models = new Float32Array(nobj * 16)
  val rects = new Float32Array(nobj * 4)
  var acc = 0.0
  var i = 0
  while i < n do
    val k = i & (nobj - 1)
    val pt = ps(k)
    val s = 0.05 * (i * 1e-4 + pt.rotY).sin
    val h = pt.rotY * 0.5
    val qy = h.sin
    val qw = h.cos
    val y2 = qy + qy
    val yy = qy * y2
    val wy = qw * y2
    val o = k * 16
    models(o) = (1 - yy).toFloat
    models(o + 1) = 0.0f
    models(o + 2) = (-wy).toFloat
    models(o + 3) = 0.0f
    models(o + 4) = 0.0f
    models(o + 5) = 1.0f
    models(o + 6) = 0.0f
    models(o + 7) = 0.0f
    models(o + 8) = wy.toFloat
    models(o + 9) = 0.0f
    models(o + 10) = (1 - yy).toFloat
    models(o + 11) = 0.0f
    models(o + 12) = pt.basePos.x.toFloat
    models(o + 13) = (pt.basePos.y + s).toFloat
    models(o + 14) = pt.basePos.z.toFloat
    models(o + 15) = 1.0f
    val r = k * 4
    rects(r) = pt.baseRect.x.toFloat
    rects(r + 1) = (pt.baseRect.y - s / 3.0).toFloat
    rects(r + 2) = pt.baseRect.z.toFloat
    rects(r + 3) = pt.baseRect.w.toFloat
    acc += models(o + 13)
    i += 1
  acc

/** Camera: `cam.viewProjMat` written to a uniform, once per "frame". */
@JSExportTopLevel("camViewProj", moduleID = "bench")
def camViewProj(n: Int): Double =
  val cam = PerspectiveCamera(aspect = 1.6, pos = Vec3(0.0, 1.6, 4.0))
  val vp = new F32Array(16)
  var acc = 0.0
  var i = 0
  while i < n do
    cam.rotH = i * 1e-5
    F32Type[Mat4].writeUniform(vp, 0, cam.viewProjMat)
    acc += vp(0)
    i += 1
  acc
