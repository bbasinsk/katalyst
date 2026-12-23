package io.github.bbasinsk.http

import io.github.bbasinsk.schema.Schema
import io.github.bbasinsk.validation.Validation

sealed class ContentType(open val contentType: String, open val contentSubtype: String) {
    val mimeType: String
        get() = "$contentType/$contentSubtype"

    data object Json : ContentType("application", "json")
    data object Plain : ContentType("text", "plain")
    data object Html : ContentType("text", "html")
    data object EventStream : ContentType("text", "event-stream")
    data object MultipartFormData : ContentType("multipart", "form-data")
    data object FormUrlEncoded : ContentType("application", "x-www-form-urlencoded")

    sealed class Image(override val contentType: String, override val contentSubtype: String) : ContentType(contentType, contentSubtype) {
        data object Jpeg : Image("image", "jpeg")
        data object Png : Image("image", "png")
        data object Gif : Image("image", "gif")
        data object Webp : Image("image", "webp")
    }

    /** A format that lives in its own module, such as `http-avro`, and brings the code that reads and writes it. */
    abstract class Encoded(contentType: String, contentSubtype: String) : ContentType(contentType, contentSubtype) {
        abstract fun <A> encode(schema: Schema<A>, value: A): ByteArray
        abstract fun <A> decode(schema: Schema<A>, bytes: ByteArray): Validation<String, A>
    }
}
