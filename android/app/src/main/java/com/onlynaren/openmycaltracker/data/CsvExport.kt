package com.onlynaren.openmycaltracker.data

/**
 * The log CSV the web app writes, on Android.
 *
 * Column order, quoting, number formatting and row order are copied from the web exporter so a
 * file from either platform opens the same way in a spreadsheet: header row, one row per log
 * entry, `date` then `hour` ascending, name and unit always quoted, numbers bare, and a leading
 * `=`, `+`, `-`, `@`, tab or carriage return escaped with `'` so a food name cannot become a
 * formula.
 */
object CsvExport {
    const val HEADER = "date,hour,name,quantity,unit,prep_style,kcal,protein_g,fat_g,carbs_g,fiber_g"

    fun buildLogsCsv(logs: List<LogEntry>): String {
        val rows = logs
            .sortedWith(compareBy({ it.date }, { it.hour }))
            .map { entry ->
                listOf(
                    entry.date,
                    entry.hour.toString(),
                    cell(entry.name),
                    number(entry.quantity),
                    cell(entry.unitLabel),
                    entry.prepStyle,
                    entry.kcal.toString(),
                    number(entry.protein),
                    number(entry.fat),
                    number(entry.carbs),
                    number(entry.fiber)
                ).joinToString(",")
            }
        return (listOf(HEADER) + rows).joinToString("\n")
    }

    fun fileName(dateKey: String): String = "openmycaltracker-logs-$dateKey.csv"

    private fun cell(value: String): String {
        val safe = if (value.isNotEmpty() && value[0] in FORMULA_PREFIXES) "'$value" else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }

    /** 2.0 prints as "2" and 1.5 as "1.5", the way the web app's String(number) does. */
    private fun number(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "0"
        return if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
    }

    private val FORMULA_PREFIXES = charArrayOf('=', '+', '-', '@', '\t', '\r')
}
