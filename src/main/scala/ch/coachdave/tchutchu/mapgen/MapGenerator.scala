package ch.coachdave.tchutchu.mapgen

import ch.coachdave.tchutchu.mapgen.GeneratedMap.{CarColors, Neutral}

import scala.collection.mutable
import scala.util.Random

/**
 * Turns the geography of a region into a balanced, playable route graph.
 *
 * Pipeline: pick well-spread cities by population, triangulate them (Delaunay),
 * keep a planar subset of the edges with a target degree, convert distances to
 * route lengths 1..6, add double routes between big cities, mark tunnels near
 * high peaks, balance the car colors, then draw tickets from shortest paths.
 *
 * The result only depends on the region data and [[GenParams]], so a map can be
 * shared as (region, cities, seed) and regenerated on demand.
 */
object MapGenerator:

  val Width = 1000.0
  val MaxHeight = 1300.0
  val Padding = 40.0

  /** Total car slots on the board (the hand-made Swiss board has 205 for two players with 40 cars each). */
  val TargetTotalLength = 190
  /** Tickets stay well below a player's 40 cars (the Swiss board's go up to 15, plus country tickets). */
  val MaxTicketPoints = 22
  val TargetAverageDegree = 3.2
  val DoubleRouteShare = 0.15
  /** A single track is a chokepoint if going around it costs at least this many more cars (or cannot be done). */
  val ChokepointDetour = 6
  /**
   * Routes this long take cards of any one color. Five or six cards of one given color is a long wait
   * (there are 12 per color); in playtests such routes at the end of a line made tickets there a trap.
   */
  val AnyColorFromLength = 6
  /** At most this share of the routes get a second track for being chokepoints. */
  val MaxChokepointShare = 0.22
  val NeutralLengthShare = 0.25
  val MinTunnelShare = 0.18
  val MaxTunnelShare = 0.45
  val MinAngleDegrees = 32.0
  /** Minimum distance (map units) between a route and any station it does not serve. */
  val StationClearance = 20.0
  /** Stations closer than this (map units, on a 1000-wide board) make labels collide. */
  val MinStationSpacing = 44.0

  case class Edge(a: Int, b: Int, dist: Double)

  /**
   * Routes that would decide games by themselves if they had one track: whoever claims it first cuts the
   * other player off, or forces a detour of [[ChokepointDetour]] cars or more. They get a second track.
   * Found by playtesting with the simulator: on sparse boards half of the kept tickets died on such routes.
   * Worst first: bridges (no way around at all), then by detour.
   */
  def chokepoints(n: Int, edges: List[(Edge, Int)]): List[(Int, Int)] =
    def detour(skip: Edge, length: Int): Int =
      val dist = Array.fill(n)(Int.MaxValue)
      val done = Array.fill(n)(false)
      dist(skip.a) = 0
      var u = skip.a
      while u != -1 && u != skip.b do
        done(u) = true
        for (e, len) <- edges if !(e eq skip) && (e.a == u || e.b == u) do
          val v = if e.a == u then e.b else e.a
          if dist(u) + len < dist(v) then dist(v) = dist(u) + len
        u = (0 until n).filter(i => !done(i) && dist(i) != Int.MaxValue).minByOption(dist(_)).getOrElse(-1)
      if dist(skip.b) == Int.MaxValue then Int.MaxValue else dist(skip.b) - length
    edges.map((e, len) => (e, detour(e, len)))
      .filter(_._2 >= ChokepointDetour)
      .sortBy((e, d) => (-d, e.a, e.b))
      .map((e, _) => (e.a, e.b))

  /** Degrees around the main land mass within which islands stay on the board. */
  val IslandMargin = 0.5

  class GenerationException(msg: String) extends RuntimeException(msg)

  /**
   * Brings an existing board up to the current balance rules, leaving stations, lengths, tunnels and
   * tickets as they are: long routes take any color, and chokepoints get a second track.
   */
  def rebalance(m: GeneratedMap): GeneratedMap =
    val recolored = m.routes.map(r => if r.length >= AnyColorFromLength then r.copy(color = Neutral) else r)
    val single = recolored.filter(_.lane == 0)
    val edges = recolored.groupBy(r => (r.from, r.to)).values.map(_.head).toList.map(r => (Edge(r.from, r.to, 0), r.length))
    val limit = math.max(0, math.round(edges.size * MaxChokepointShare).toInt - recolored.count(_.lane == 2))
    val choke = chokepoints(m.stations.size, edges).filter(k => single.exists(r => (r.from, r.to) == k)).take(limit).toSet
    val used = mutable.Map.empty[String, Int].withDefaultValue(0)
    recolored.foreach(r => used(r.color) += r.length)
    val routes = recolored.flatMap { r =>
      if r.lane == 0 && choke((r.from, r.to)) then
        val color = if r.length >= AnyColorFromLength then Neutral else CarColors.filterNot(_ == r.color).minBy(c => (used(c), c))
        used(color) += r.length
        List(r.copy(lane = 1), r.copy(id = r.id.stripSuffix("_1") + "_2", color = color, lane = 2))
      else List(r)
    }.sortBy(_.id)
    m.copy(routes = routes, stats = computeStats(m.stations.size, routes, m.tickets))

  /** Wikidata sometimes hands back the administrative unit ("Metropolitan City of Palermo") instead of the town. */
  def tidyName(name: String): String =
    name.trim.replaceFirst("(?i)^(metropolitan city|city|municipality|province) of ", "")

  def generate(data: RegionData, params: GenParams): GeneratedMap =
    val rnd = new Random(params.seed)

    // Boundaries that run out to sea (Tokyo's reaches the Izu islands) only show their islands once clipped to land:
    // keep the ones close to the main land mass.
    val outlineLatLon = OsmRegionSource.dropOutlyingIslands(LandMask.clip(data.outline.filter(_.size >= 3)), IslandMargin)
    if outlineLatLon.isEmpty then throw GenerationException(s"No boundary found for ${data.name}")
    val (proj, height) = Geometry.fitProjection(outlineLatLon.flatten, Width, Padding, MaxHeight)
    val outlinePts = outlineLatLon.map(r => r.map(proj(_)).toVector)

    // 1. Cities
    val candidates = data.places
      .map(p => p.copy(name = tidyName(p.name)))
      .filter(p => p.name.trim.nonEmpty)
      .map(p => (p, proj(p.pos)))
      .filter((_, pt) => Geometry.inside(pt, outlinePts))
      .groupBy(_._1.name).values.map(_.maxBy(_._1.population)).toList // one station per name
      .sortBy((p, _) => (-p.population, p.name, p.osmId))
    if candidates.size < GenParams.MinCities then
      throw GenerationException(s"Only ${candidates.size} towns and villages found in ${data.name}; try a larger region")
    val chosen = pickSpread(candidates, params.cities, outlinePts)
    val stationPts = chosen.map(_._2).toVector
    val n = stationPts.size

    // 2. Graph
    val outsidePenalty = (e: Edge) =>
      (if crossesOutside(stationPts(e.a), stationPts(e.b), outlinePts) then 4.0 else 1.0) *
        (if passesNearStation(e, stationPts) then 3.0 else 1.0)
    val delaunay = Delaunay.edges(stationPts).toList.map((a, b) => Edge(a, b, stationPts(a).dist(stationPts(b))))
    val mst = kruskal(n, delaunay, e => e.dist * outsidePenalty(e))
    val selected = selectEdges(n, stationPts, delaunay, mst, outlinePts)

    // 3. Lengths: one global scale so the board has ~TargetTotalLength car slots, counting both tracks of doubles
    val doubleCount = math.round(selected.size * DoubleRouteShare).toInt
    val unit = findUnit(selected.map(_.dist), TargetTotalLength, doubleCount)
    val mstSet = mst.map(e => (e.a, e.b)).toSet
    val scaled = selected
      .map(e => (e, carsFor(e.dist, unit)))
      .filter((e, len) => len <= 6 || mstSet((e.a, e.b)))
      .map((e, len) => (e, math.min(6, len)))
    // Towns bunched in valleys make distances too uneven for one scale: most hops round to 1 car and the
    // long ones drop out. Then rank the routes by distance and hand out lengths by a fixed mix instead.
    val withLength =
      val dropped = selected.size - scaled.size
      val ones = scaled.count(_._2 == 1)
      val uneven = scaled.map(_._2).sum * (1 + DoubleRouteShare) < 0.8 * TargetTotalLength ||
        dropped > selected.size * 0.15 || ones > scaled.size * 0.35
      if uneven then rankLengths(selected, doubleCount) else scaled

    // 4. Double routes between the largest neighbouring cities
    val pop = chosen.map(_._1.population).toVector
    val popRank = pop.zipWithIndex.sortBy(-_._1).map(_._2).zipWithIndex.toMap
    val bigCity = (i: Int) => popRank(i) < math.max(4, (n * 0.45).toInt)
    // First the tracks the board cannot do without (see chokepoints), then the busiest city pairs.
    val choke = chokepoints(n, withLength).take(math.round(selected.size * MaxChokepointShare).toInt)
    val doubles = (choke ++ withLength
      .filter((e, len) => bigCity(e.a) && bigCity(e.b) && len <= 4 && !choke.contains((e.a, e.b)))
      .sortBy((e, _) => (popRank(e.a) + popRank(e.b), e.a, e.b))
      .take(math.max(0, doubleCount - choke.size))
      .map((e, _) => (e.a, e.b))).toSet

    // 5. Tunnels near high terrain
    val peakPts = data.peaks.map(p => (proj(p.pos), p.elevation)).filter((pt, _) => Geometry.inside(pt, outlinePts))
    val tunnelEdges = chooseTunnels(withLength, stationPts, peakPts, unit, rnd)

    // 6. Expand to routes and balance colors
    case class Proto(a: Int, b: Int, length: Int, tunnel: Boolean, lane: Int)
    val protos = withLength.flatMap { (e, len) =>
      val tunnel = tunnelEdges((e.a, e.b))
      if doubles((e.a, e.b)) then List(Proto(e.a, e.b, len, tunnel, 1), Proto(e.a, e.b, len, tunnel, 2))
      else List(Proto(e.a, e.b, len, tunnel, 0))
    }
    val colors = assignColors(protos.map(p => (p.a, p.b, p.length, p.lane)), rnd)

    val stations = chosen.zipWithIndex.map { case ((place, pt), i) =>
      MapStation(i, place.name, round1(pt.x), round1(pt.y), place.population, place.pos.lat, place.pos.lon)
    }
    val code = stationCodes(stations.map(_.name))
    val routes = protos.zip(colors).map { (p, color) =>
      MapRoute(s"${code(p.a)}_${code(p.b)}_${math.max(1, p.lane)}", p.a, p.b, p.length, color, p.tunnel, p.lane)
    }.sortBy(_.id)

    // 7. Tickets
    val tickets = chooseTickets(n, routes, rnd)

    val outlineOut = outlinePts.map(r => MapPath(Geometry.simplify(r, 0.8).map(p => List(round1(p.x), round1(p.y))).toList, closed = true))
    val lakesOut = data.lakes.flatMap { lake =>
      val rings = lake.rings.map(_.map(proj(_)).toVector)
        .filter(r => r.size >= 3 && Geometry.polygonArea(r) > 30)
        .filter(r => r.exists(p => Geometry.inside(p, outlinePts)))
      if rings.isEmpty then None
      else Some(MapLake(lake.name, rings.map(r => MapPath(Geometry.simplify(r, 0.8).map(p => List(round1(p.x), round1(p.y))).toList, closed = true))))
    }
    val peaksOut = peakPts.sortBy(-_._2).take(40).map((pt, ele) => MapPeak("", round1(pt.x), round1(pt.y), ele))

    GeneratedMap(
      id = mapId(params),
      title = data.name,
      region = params.region,
      cities = params.cities,
      seed = params.seed,
      width = Width,
      height = round1(height),
      outline = outlineOut,
      lakes = lakesOut,
      peaks = peaksOut,
      stations = stations,
      routes = routes,
      tickets = tickets,
      stats = computeStats(n, routes, tickets),
      attribution = GeneratedMap.Attribution
    )

  def mapId(p: GenParams): String =
    val slug = p.region.toLowerCase.replaceAll("[^\\p{L}\\p{N}]+", "-").replaceAll("^-|-$", "")
    s"$slug-${p.cities}-${p.seed}"

  private def round1(d: Double): Double = math.round(d * 10) / 10.0

  /**
   * Greedy spread: biggest cities first, skipping any too close to one already chosen; shrink the spacing until
   * enough are found. The spacing never drops below [[MinStationSpacing]]: a region whose towns crowd into a few
   * valleys gets fewer stations (down to [[GenParams.MinCities]]) rather than a cluster of unreadable labels.
   */
  private def pickSpread(cands: List[(GeoPlace, Pt)], target: Int, outline: List[Vector[Pt]]): List[(GeoPlace, Pt)] =
    val area = outline.map(Geometry.polygonArea).sum
    def pick(spacing: Double) =
      val acc = mutable.ListBuffer.empty[(GeoPlace, Pt)]
      for c <- cands if acc.size < target do
        if acc.forall(a => a._2.dist(c._2) >= spacing) then acc += c
      acc.toList
    val spacings = Iterator.iterate(math.sqrt(area / target) * 0.75)(_ * 0.92).take(40).toList
    val (roomy, tight) = spacings.partition(_ >= MinStationSpacing)
    roomy.iterator.map(pick).find(_.size >= target)
      .orElse(roomy.lastOption.map(pick).filter(_.size >= GenParams.MinCities))
      .getOrElse(tight.iterator.map(pick).find(_.size >= GenParams.MinCities).getOrElse(pick(spacings.last)))

  private def crossesOutside(a: Pt, b: Pt, outline: List[Vector[Pt]]): Boolean =
    (1 to 9).exists { i =>
      val t = i / 10.0
      !Geometry.inside(a + (b - a) * t, outline)
    }

  /** Routes that graze another station look like they stop there; keep them only if needed for connectivity. */
  private def passesNearStation(e: Edge, pts: Vector[Pt]): Boolean =
    pts.indices.exists(k => k != e.a && k != e.b && Geometry.distToSegment(pts(k), pts(e.a), pts(e.b)) < StationClearance)

  private def kruskal(n: Int, edges: List[Edge], weight: Edge => Double): List[Edge] =
    val parent = Array.tabulate(n)(identity)
    def find(i: Int): Int = if parent(i) == i then i else { parent(i) = find(parent(i)); parent(i) }
    edges.sortBy(e => (weight(e), e.a, e.b)).filter { e =>
      val (ra, rb) = (find(e.a), find(e.b))
      if ra != rb then { parent(ra) = rb; true } else false
    }

  private def angleBetween(at: Pt, p: Pt, q: Pt): Double =
    val u = p - at
    val v = q - at
    math.toDegrees(math.acos(math.max(-1, math.min(1, u.dot(v) / (u.norm * v.norm)))))

  /** MST + Delaunay edges by increasing length, avoiding sea crossings and acute angles, until the target degree. */
  private def selectEdges(n: Int, pts: Vector[Pt], delaunay: List[Edge], mst: List[Edge], outline: List[Vector[Pt]]): List[Edge] =
    val chosen = mutable.LinkedHashSet.from(mst)
    val adj = Array.fill(n)(mutable.ListBuffer.empty[Int])
    mst.foreach(e => { adj(e.a) += e.b; adj(e.b) += e.a })
    // small boards need a denser network to offer enough car slots
    val degree = if n < 28 then TargetAverageDegree + 0.4 else TargetAverageDegree
    val targetEdges = math.round(n * degree / 2).toInt
    val medianDist = delaunay.map(_.dist).sorted.apply(delaunay.size / 2)
    for e <- delaunay.sortBy(e => (e.dist, e.a, e.b)) if chosen.size < targetEdges && !chosen(e) do
      val okAngles =
        adj(e.a).forall(o => angleBetween(pts(e.a), pts(e.b), pts(o)) >= MinAngleDegrees) &&
        adj(e.b).forall(o => angleBetween(pts(e.b), pts(e.a), pts(o)) >= MinAngleDegrees)
      val okDegree = adj(e.a).size < 6 && adj(e.b).size < 6
      val okLength = e.dist <= medianDist * 2.2
      if okAngles && okDegree && okLength && !crossesOutside(pts(e.a), pts(e.b), outline) && !passesNearStation(e, pts) then
        chosen += e
        adj(e.a) += e.b
        adj(e.b) += e.a
    chosen.toList

  /**
   * Cars for a distance. A convex curve stretches the range, giving more 1-car hops and some long 5-6 car lines:
   * players start with 4 mixed cards, so short routes let them claim something early.
   */
  private def carsFor(dist: Double, unit: Double): Int = math.max(1, math.round(math.pow(dist / unit, 2.0)).toInt)

  /**
   * Lengths by distance rank: the q-th quantile gets 1 + 6 q^gamma cars (capped at 6), with gamma chosen so the
   * board has about `TargetTotalLength` car slots. Same order as distances, without depending on their spread.
   */
  private def rankLengths(edges: List[Edge], doubleCount: Int): List[(Edge, Int)] =
    val sorted = edges.sortBy(e => (e.dist, e.a, e.b))
    def lens(gamma: Double) = sorted.indices.map(i => math.min(6, 1 + (6 * math.pow((i + 0.5) / sorted.size, gamma)).toInt))
    def total(gamma: Double) = { val l = lens(gamma); l.sum + (l.sum.toDouble / l.size * doubleCount).toInt }
    var (lo, hi) = (0.4, 4.0) // total falls as gamma grows
    for _ <- 0 until 40 do
      val mid = (lo + hi) / 2
      if total(mid) > TargetTotalLength then lo = mid else hi = mid
    sorted.zip(lens(hi))

  /** Scale (map units per car) whose rounded lengths, plus the second track of doubles, sum to about `target`. */
  private def findUnit(dists: List[Double], target: Int, doubleCount: Int): Double =
    def total(u: Double): Int =
      val lens = dists.map(d => math.min(6, carsFor(d, u)))
      lens.sum + (lens.sum.toDouble / lens.size * doubleCount).toInt
    var lo = dists.min / 6
    var hi = dists.max * 2
    for _ <- 0 until 60 do
      val mid = (lo + hi) / 2
      if total(mid) > target then lo = mid else hi = mid
    hi

  private def chooseTunnels(edges: List[(Edge, Int)], pts: Vector[Pt], peaks: List[(Pt, Double)], unit: Double, rnd: Random): Set[(Int, Int)] =
    val m = edges.size
    val maxT = math.round(m * MaxTunnelShare).toInt
    val minT = math.round(m * MinTunnelShare).toInt
    // terrain score: elevation of the highest peak near the route (0 if none)
    val score = edges.map { (e, _) =>
      val near = peaks.filter((p, _) => Geometry.distToSegment(p, pts(e.a), pts(e.b)) < unit * 0.7)
      ((e.a, e.b), if near.isEmpty then 0.0 else near.map(_._2).max)
    }
    val threshold = 1500.0
    val mountainous = score.filter(_._2 >= threshold).sortBy(-_._2).map(_._1).take(maxT)
    if mountainous.size >= minT then mountainous.toSet
    else
      // flat region: locomotives are only playable on tunnels, so still add some, preferring hillier and longer routes
      val rest = rnd.shuffle(edges.filterNot(e => mountainous.contains((e._1.a, e._1.b))))
        .sortBy((e, len) => (-score.find(_._1 == (e.a, e.b)).map(_._2).getOrElse(0.0), -len))
      (mountainous ++ rest.take(minT - mountainous.size).map((e, _) => (e.a, e.b))).toSet

  /** Greedy color assignment balancing total length per color, avoiding repeats at a station and on both tracks of a double. */
  private def assignColors(routes: List[(Int, Int, Int, Int)], rnd: Random): List[String] =
    val total = routes.map(_._3).sum
    val neutralTarget = total * NeutralLengthShare
    val colorTarget = (total - neutralTarget) / CarColors.size
    val used = mutable.Map.empty[String, Int].withDefaultValue(0)
    val atStation = mutable.Map.empty[Int, mutable.ListBuffer[String]]
    val result = Array.fill(routes.size)("")
    val order = rnd.shuffle(routes.indices.toList).sortBy(i => -routes(i)._3)
    for i <- order do
      val (a, b, len, lane) = routes(i)
      val sibling = routes.indices.find(j => j != i && routes(j)._1 == a && routes(j)._2 == b && lane > 0).map(result(_)).filter(_.nonEmpty)
      val options = if len >= AnyColorFromLength then List(Neutral) else (Neutral :: CarColors).filterNot(c => sibling.contains(c) && c != Neutral)
      def cost(c: String): Double =
        val target = if c == Neutral then neutralTarget else colorTarget
        val fill = (used(c) + len) / target
        val clash = Seq(a, b).map(s => atStation.get(s).map(_.count(_ == c)).getOrElse(0)).sum
        fill + (if c == Neutral then 0.15 * clash else 0.45 * clash) + rnd.nextDouble() * 0.05
      val c = options.minBy(cost)
      result(i) = c
      used(c) += len
      atStation.getOrElseUpdate(a, mutable.ListBuffer.empty) += c
      atStation.getOrElseUpdate(b, mutable.ListBuffer.empty) += c
    result.toList

  /** All-pairs shortest path lengths in car slots (Floyd–Warshall; n ≤ 50). */
  def shortestPaths(n: Int, routes: List[MapRoute]): Array[Array[Int]] =
    val inf = Int.MaxValue / 4
    val d = Array.tabulate(n, n)((i, j) => if i == j then 0 else inf)
    for r <- routes do
      d(r.from)(r.to) = math.min(d(r.from)(r.to), r.length)
      d(r.to)(r.from) = math.min(d(r.to)(r.from), r.length)
    for k <- 0 until n; i <- 0 until n; j <- 0 until n do
      if d(i)(k) + d(k)(j) < d(i)(j) then d(i)(j) = d(i)(k) + d(k)(j)
    d

  /** Tickets worth the shortest path length, spread over short / medium / long trips and over all cities. */
  private def chooseTickets(n: Int, routes: List[MapRoute], rnd: Random): List[MapTicket] =
    val d = shortestPaths(n, routes)
    val count = math.max(30, math.min(46, n + 4))
    val pairs = for i <- 0 until n; j <- i + 1 until n if d(i)(j) >= 3 && d(i)(j) <= MaxTicketPoints yield (i, j, d(i)(j))
    // same spread as the Swiss board: ~40% short, ~40% medium, ~20% long
    val shortMax = 8
    val mediumMax = 14
    val bins = List(
      (pairs.filter(_._3 <= shortMax), 0.40),
      (pairs.filter(p => p._3 > shortMax && p._3 <= mediumMax), 0.40),
      (pairs.filter(_._3 > mediumMax), 0.20)
    )
    val usage = Array.fill(n)(0)
    val maxUse = math.ceil(count * 2.0 / n * 1.6).toInt
    val picked = mutable.LinkedHashSet.empty[(Int, Int, Int)]
    def take(pool: Seq[(Int, Int, Int)], k: Int): Unit =
      var left = k
      for p <- rnd.shuffle(pool).sortBy(p => usage(p._1) + usage(p._2)) if left > 0 do
        if !picked(p) && usage(p._1) < maxUse && usage(p._2) < maxUse then
          picked += p
          usage(p._1) += 1
          usage(p._2) += 1
          left -= 1
    for (pool, share) <- bins do take(pool, math.round(count * share).toInt)
    // make sure every city appears on at least one ticket
    for s <- 0 until n if usage(s) == 0 do take(pairs.filter(p => p._1 == s || p._2 == s), 1)
    if picked.size < count then take(pairs, count - picked.size)
    picked.toList.map((a, b, pts) => if rnd.nextBoolean() then MapTicket(a, b, pts) else MapTicket(b, a, pts))

  /** Short unique codes (first letters of the name) used to build readable route ids. */
  private def stationCodes(names: List[String]): Vector[String] =
    val used = mutable.Set.empty[String]
    names.map { name =>
      val letters = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)
        .replaceAll("\\p{M}", "").toUpperCase.replaceAll("[^A-Z]", "")
      val base = (letters + "XXX").take(3)
      val code = Iterator.from(0).map(i => if i == 0 then base else s"$base$i").find(c => !used(c)).get
      used += code
      code
    }.toVector

  def computeStats(n: Int, routes: List[MapRoute], tickets: List[MapTicket]): MapStats =
    val byPair = routes.groupBy(r => (r.from, r.to))
    val degree = Array.fill(n)(0)
    byPair.keys.foreach((a, b) => { degree(a) += 1; degree(b) += 1 })
    val lengthByColor = routes.groupMapReduce(_.color)(_.length)(_ + _)
    val colored = CarColors.map(c => lengthByColor.getOrElse(c, 0))
    val d = shortestPaths(n, routes)
    MapStats(
      routeCount = routes.size,
      totalLength = routes.map(_.length).sum,
      doubleRoutes = byPair.count(_._2.size > 1),
      tunnels = routes.count(_.tunnel),
      lengthHistogram = routes.groupMapReduce(_.length.toString)(_ => 1)(_ + _),
      lengthByColor = lengthByColor,
      colorBalance = if colored.max == 0 then 0 else math.round(colored.min.toDouble / colored.max * 100) / 100.0,
      minDegree = degree.min,
      maxDegree = degree.max,
      averageDegree = math.round(degree.sum.toDouble / n * 100) / 100.0,
      ticketCount = tickets.size,
      ticketPointsHistogram = tickets.groupMapReduce(_.points.toString)(_ => 1)(_ + _),
      connected = d(0).forall(_ < Int.MaxValue / 4)
    )
