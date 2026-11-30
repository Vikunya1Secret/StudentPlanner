package com.klein.studentplanner.serialization

import com.fasterxml.jackson.core.ErrorReportConfiguration
import com.fasterxml.jackson.core.JsonFactory
import com.fasterxml.jackson.core.JsonParser
import com.fasterxml.jackson.core.JsonToken
import com.fasterxml.jackson.core.StreamReadFeature
import com.klein.studentplanner.model.Assignment
import java.io.IOException
import java.io.Reader

private val factory = JsonFactory.builder()
    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
    .disable(StreamReadFeature.INCLUDE_SOURCE_IN_LOCATION)
    .errorReportConfiguration(ErrorReportConfiguration.builder().maxErrorTokenLength(0).build())
    .build()

internal fun readAssignmentFile(reader: Reader): List<Assignment?> = factory.createParser(reader).use { parser ->
    if (parser.nextToken() != JsonToken.START_ARRAY) {
        throw IOException("Invalid assignment file: expected a JSON array")
    }
    val assignments = mutableListOf<Assignment?>()
    while (parser.nextToken() != JsonToken.END_ARRAY) {
        assignments += when (parser.currentToken()) {
            JsonToken.START_OBJECT -> parser.readAssignment()
            null -> throw IOException("Invalid assignment file: incomplete array")
            else -> {
                parser.skipChildren()
                null
            }
        }
    }
    if (parser.nextToken() != null) {
        throw IOException("Invalid assignment file: unexpected data after array")
    }
    assignments
}

private fun JsonParser.readAssignment(): Assignment? {
    val fields = mutableMapOf<String, Any?>()
    while (nextToken() == JsonToken.FIELD_NAME) {
        val name = currentName()
        fields[name] = when (nextToken()) {
            JsonToken.VALUE_STRING -> text
            JsonToken.VALUE_NUMBER_INT -> numberValue
            JsonToken.VALUE_NULL -> null
            JsonToken.VALUE_TRUE -> true
            JsonToken.VALUE_FALSE -> false
            else -> {
                skipChildren()
                Unit
            }
        }
    }
    if (currentToken() != JsonToken.END_OBJECT) {
        throw IOException("Invalid assignment file: incomplete record")
    }
    return parseAssignment(fields::get)
}
