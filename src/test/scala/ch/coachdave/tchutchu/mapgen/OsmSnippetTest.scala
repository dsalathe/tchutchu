package ch.coachdave.tchutchu.mapgen

import org.scalatest.funsuite.AnyFunSuite

class OsmSnippetTest extends AnyFunSuite:
  test("snippet strips html and shortens long bodies") {
    assert(OsmRegionSource.snippet("<html><body><p>Too many\n requests</p></body></html>") == "Too many requests")
    assert(OsmRegionSource.snippet("") == "(empty body)")
    assert(OsmRegionSource.snippet("x" * 200, 10) == "x" * 10 + "…")
  }
