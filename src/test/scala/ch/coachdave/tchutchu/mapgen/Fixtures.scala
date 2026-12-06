package ch.coachdave.tchutchu.mapgen

import scala.util.Random

/** Hand-made, approximate geography used to test the generator without network access. */
object Fixtures:

  private def ll(pairs: (Double, Double)*): List[LatLon] = pairs.map((lat, lon) => LatLon(lat, lon)).toList

  /** Rough outline of Switzerland (clockwise from Geneva). */
  val swissOutline: List[LatLon] = ll(
    (46.13, 5.96), (46.36, 6.10), (46.60, 6.13), (46.78, 6.44), (47.00, 6.70), (47.10, 6.95), (47.30, 7.05),
    (47.45, 6.95), (47.50, 7.20), (47.45, 7.40), (47.59, 7.59), (47.55, 8.20), (47.60, 8.43), (47.70, 8.60),
    (47.80, 8.70), (47.65, 8.90), (47.66, 9.18), (47.50, 9.55), (47.25, 9.55), (47.05, 9.60), (46.95, 9.88),
    (46.88, 10.25), (46.65, 10.49), (46.50, 10.45), (46.35, 10.15), (46.25, 10.12), (46.40, 9.70), (46.30, 9.45),
    (46.05, 9.25), (45.85, 9.05), (45.82, 8.90), (46.00, 8.70), (46.10, 8.45), (46.25, 8.15), (45.95, 7.85),
    (45.92, 7.55), (45.87, 7.05), (46.10, 6.80), (46.30, 6.75), (46.40, 6.52), (46.27, 6.26), (46.13, 6.12), (46.13, 5.96)
  )

  val swissPlaces: List[GeoPlace] = List(
    ("Zürich", 47.377, 8.540, 420000L), ("Genève", 46.204, 6.143, 203000L), ("Basel", 47.560, 7.588, 173000L),
    ("Lausanne", 46.520, 6.633, 140000L), ("Bern", 46.948, 7.447, 134000L), ("Winterthur", 47.500, 8.724, 114000L),
    ("Luzern", 47.050, 8.309, 82000L), ("St. Gallen", 47.424, 9.377, 76000L), ("Lugano", 46.004, 8.951, 63000L),
    ("Biel/Bienne", 47.137, 7.247, 55000L), ("Thun", 46.758, 7.628, 43000L), ("Bellinzona", 46.195, 9.024, 43000L),
    ("Köniz", 46.924, 7.414, 42000L), ("Fribourg", 46.806, 7.162, 38000L), ("Schaffhausen", 47.696, 8.635, 36000L),
    ("Chur", 46.853, 9.530, 37000L), ("Uster", 47.347, 8.721, 35000L), ("Sion", 46.233, 7.360, 34000L),
    ("Emmen", 47.078, 8.273, 31000L), ("Neuchâtel", 46.990, 6.931, 44000L), ("Zug", 47.166, 8.516, 31000L),
    ("Yverdon-les-Bains", 46.778, 6.641, 30000L), ("Kriens", 47.034, 8.279, 28000L), ("Rapperswil-Jona", 47.227, 8.818, 27000L),
    ("Dübendorf", 47.397, 8.618, 29000L), ("Montreux", 46.431, 6.911, 26000L), ("Frauenfeld", 47.557, 8.899, 26000L),
    ("Wetzikon", 47.326, 8.797, 25000L), ("Baar", 47.196, 8.528, 24000L), ("Aarau", 47.392, 8.044, 22000L),
    ("Wil", 47.461, 9.045, 24000L), ("Bulle", 46.619, 7.057, 24000L), ("Kreuzlingen", 47.650, 9.175, 22000L),
    ("Olten", 47.350, 7.903, 18000L), ("Baden", 47.473, 8.306, 19000L), ("Solothurn", 47.208, 7.537, 17000L),
    ("La Chaux-de-Fonds", 47.100, 6.826, 37000L), ("Martigny", 46.102, 7.072, 20000L), ("Locarno", 46.170, 8.795, 16000L),
    ("Brig", 46.316, 7.988, 13000L), ("Interlaken", 46.686, 7.863, 6000L), ("Davos", 46.802, 9.836, 11000L),
    ("Sargans", 47.048, 9.443, 6000L), ("Schwyz", 47.020, 8.653, 15000L), ("Delémont", 47.365, 7.344, 13000L),
    ("Burgdorf", 47.059, 7.627, 16000L), ("Langenthal", 47.214, 7.789, 16000L), ("Visp", 46.294, 7.882, 8000L),
    ("Altdorf", 46.880, 8.644, 9000L), ("St. Moritz", 46.498, 9.838, 5000L), ("Andermatt", 46.636, 8.594, 1500L),
    ("Glarus", 47.040, 9.068, 12000L), ("Sierre", 46.292, 7.535, 17000L), ("Nyon", 46.383, 6.239, 22000L),
    ("Morges", 46.511, 6.498, 16000L), ("Vevey", 46.461, 6.843, 20000L), ("Herisau", 47.386, 9.279, 15000L)
  ).zipWithIndex.map { case ((name, lat, lon, pop), i) => GeoPlace(i.toLong, name, LatLon(lat, lon), pop, if pop >= 100000 then "city" else "town") }

  val swissPeaks: List[GeoPeak] = List(
    ("Dufourspitze", 45.937, 7.867, 4634.0), ("Dom", 46.094, 7.859, 4545.0), ("Weisshorn", 46.101, 7.716, 4506.0),
    ("Matterhorn", 45.976, 7.658, 4478.0), ("Finsteraarhorn", 46.537, 8.126, 4274.0), ("Jungfrau", 46.537, 7.962, 4158.0),
    ("Piz Bernina", 46.382, 9.908, 4049.0), ("Tödi", 46.811, 8.915, 3614.0), ("Titlis", 46.772, 8.437, 3238.0),
    ("Säntis", 47.249, 9.343, 2502.0), ("Pilatus", 46.979, 8.254, 2128.0), ("Rigi", 47.056, 8.485, 1798.0),
    ("Grand Combin", 45.937, 7.299, 4314.0), ("Les Diablerets", 46.304, 7.192, 3210.0), ("Wildstrubel", 46.400, 7.528, 3244.0),
    ("Piz Kesch", 46.623, 9.873, 3418.0), ("Rheinwaldhorn", 46.494, 9.040, 3402.0), ("Oberalpstock", 46.718, 8.762, 3328.0),
    ("Dammastock", 46.643, 8.420, 3630.0), ("Ringelspitz", 46.890, 9.330, 3248.0), ("Chasseral", 47.133, 7.059, 1606.0),
    ("Moléson", 46.548, 7.016, 2002.0), ("Napf", 47.004, 7.940, 1408.0), ("Monte Generoso", 45.931, 9.020, 1701.0)
  ).map((n, lat, lon, e) => GeoPeak(n, LatLon(lat, lon), e))

  val swissLakes: List[GeoLake] = List(
    GeoLake("Lac Léman", List(ll((46.21, 6.15), (46.37, 6.20), (46.51, 6.55), (46.47, 6.88), (46.39, 6.92), (46.40, 6.60), (46.30, 6.35), (46.21, 6.15)))),
    GeoLake("Zürichsee", List(ll((47.36, 8.54), (47.30, 8.60), (47.21, 8.86), (47.20, 8.84), (47.28, 8.58), (47.36, 8.54))))
  )

  val switzerland: RegionData = RegionData("Switzerland", List(swissOutline), swissPlaces, swissPeaks, swissLakes)

  /** A flat, roughly square region with random towns, for property tests across many seeds. */
  def synthetic(seed: Long, towns: Int = 80): RegionData =
    val rnd = new Random(seed)
    val outline = ll((48.0, 2.0), (48.0, 4.0), (49.2, 4.2), (49.4, 3.0), (49.2, 2.0), (48.0, 2.0))
    val places = (0 until towns).map { i =>
      GeoPlace(i.toLong, s"Town $i", LatLon(48.05 + rnd.nextDouble() * 1.1, 2.05 + rnd.nextDouble() * 1.9), (1000 + rnd.nextInt(200000)).toLong, "town")
    }.toList
    RegionData(s"Synthetic $seed", List(outline), places, Nil, Nil)
