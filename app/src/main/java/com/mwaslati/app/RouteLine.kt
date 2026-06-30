package com.mwaslati.app

import org.json.JSONObject

data class RouteLine(
    val id: String,
    val number: String,
    val type: String,
    val start: String,
    val end: String,
    val path: String,
    val region: String,
    val sourceSheet: String,
    val sourceRow: Int,
    val sourceStartInferred: Boolean,
) {
    val searchable: String = "$number $type $start $path $end"

    fun toJson(): String = JSONObject()
        .put("id", id)
        .put("number", number)
        .put("type", type)
        .put("start", start)
        .put("end", end)
        .put("path", path)
        .put("region", region)
        .toString()

    companion object {
        fun fromJson(json: JSONObject) = RouteLine(
            id = json.getString("id"),
            number = json.optString("number"),
            type = json.optString("type"),
            start = json.optString("start"),
            end = json.optString("end"),
            path = json.optString("path"),
            region = json.optString("region"),
            sourceSheet = json.optString("sourceSheet"),
            sourceRow = json.optInt("sourceRow"),
            sourceStartInferred = json.optBoolean("sourceStartInferred"),
        )
    }
}
