package ch.coachdave.tchutchu.mapgen

/** Bowyer–Watson Delaunay triangulation, sufficient for the few dozen stations of a map. */
object Delaunay:

  /** Returns the undirected edges (i < j) of the triangulation of `pts`. */
  def edges(pts: IndexedSeq[Pt]): Set[(Int, Int)] =
    val n = pts.size
    if n < 2 then Set.empty
    else if n == 2 then Set((0, 1))
    else
      val minX = pts.map(_.x).min
      val maxX = pts.map(_.x).max
      val minY = pts.map(_.y).min
      val maxY = pts.map(_.y).max
      val d = math.max(maxX - minX, maxY - minY) * 20 + 1
      val cx = (minX + maxX) / 2
      val cy = (minY + maxY) / 2
      val all = pts ++ Vector(Pt(cx - d, cy - d), Pt(cx + d, cy - d), Pt(cx, cy + d))
      case class Tri(a: Int, b: Int, c: Int):
        private val (ccx, ccy, r2) =
          val (ax, ay, bx, by, qx, qy) = (all(a).x, all(a).y, all(b).x, all(b).y, all(c).x, all(c).y)
          val dd = 2 * (ax * (by - qy) + bx * (qy - ay) + qx * (ay - by))
          if math.abs(dd) < 1e-12 then (0.0, 0.0, Double.PositiveInfinity)
          else
            val ux = ((ax * ax + ay * ay) * (by - qy) + (bx * bx + by * by) * (qy - ay) + (qx * qx + qy * qy) * (ay - by)) / dd
            val uy = ((ax * ax + ay * ay) * (qx - bx) + (bx * bx + by * by) * (ax - qx) + (qx * qx + qy * qy) * (bx - ax)) / dd
            (ux, uy, (ax - ux) * (ax - ux) + (ay - uy) * (ay - uy))
        def inCircumcircle(p: Pt): Boolean =
          if r2.isInfinite then true else (p.x - ccx) * (p.x - ccx) + (p.y - ccy) * (p.y - ccy) < r2 - 1e-9
        def edgeList: List[(Int, Int)] = List((a, b), (b, c), (c, a))
      var tris = List(Tri(n, n + 1, n + 2))
      for i <- 0 until n do
        val p = all(i)
        val (bad, good) = tris.partition(_.inCircumcircle(p))
        val edgeCount = bad.flatMap(_.edgeList).map((u, v) => (math.min(u, v), math.max(u, v))).groupBy(identity).view.mapValues(_.size)
        val boundary = edgeCount.collect { case (e, 1) => e }
        tris = good ++ boundary.map((u, v) => Tri(u, v, i))
      tris.flatMap(_.edgeList)
        .filter((u, v) => u < n && v < n)
        .map((u, v) => (math.min(u, v), math.max(u, v)))
        .toSet
