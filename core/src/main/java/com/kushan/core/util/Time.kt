package com.kushan.core.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Time {
    fun hhmm(millis: Long): String =
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(millis))

    fun stamp(millis: Long): String =
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
}
