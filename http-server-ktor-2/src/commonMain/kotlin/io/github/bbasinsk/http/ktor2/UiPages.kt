package io.github.bbasinsk.http.ktor2

import io.github.bbasinsk.http.openapi.redocHtml
import io.github.bbasinsk.http.openapi.stoplightHtml
import io.github.bbasinsk.http.openapi.swaggerHtml
import io.ktor.http.ContentType
import io.ktor.server.application.call
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

fun Route.stoplight(path: String = "stoplight", specPath: String) =
    get(path) { call.respondText(stoplightHtml(specPath), ContentType.Text.Html) }

fun Route.swagger(path: String = "swagger", specPath: String) =
    get(path) { call.respondText(swaggerHtml(specPath), ContentType.Text.Html) }

fun Route.redoc(path: String = "/redoc", specPath: String) =
    get(path) { call.respondText(redocHtml(specPath), ContentType.Text.Html) }
