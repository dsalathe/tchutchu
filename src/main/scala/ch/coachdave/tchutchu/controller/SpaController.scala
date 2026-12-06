package ch.coachdave.tchutchu.controller

import org.springframework.stereotype.Controller
import org.springframework.web.bind.annotation.GetMapping

/** Serves the Vue app for its client-side routes, so deep links such as shared map URLs work. */
@Controller
class SpaController:
  @GetMapping(path = Array("/rules", "/technical", "/maps", "/maps/view"))
  def index(): String = "forward:/index.html"
