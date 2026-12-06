package ch.coachdave.tchutchu

import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer
import org.springframework.stereotype.Component
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.scala.DefaultScalaModule

/** Registers Scala support (case classes, Option, Scala collections) on Spring's Jackson 3 JsonMapper. */
@Component
class ObjectMapperCustomizer extends JsonMapperBuilderCustomizer :
  override def customize(builder: JsonMapper.Builder): Unit =
    builder.addModule(DefaultScalaModule)
