package com.chatflow.android.feature.profile

import java.util.Calendar

internal fun isBirthdaySelectable(dateMillis: Long, nowMillis: Long): Boolean {
    val candidate = Calendar.getInstance().apply { timeInMillis = dateMillis }
    val today = Calendar.getInstance().apply { timeInMillis = nowMillis }
    return candidate.get(Calendar.YEAR) < today.get(Calendar.YEAR) ||
        (candidate.get(Calendar.YEAR) == today.get(Calendar.YEAR) &&
            candidate.get(Calendar.DAY_OF_YEAR) <= today.get(Calendar.DAY_OF_YEAR))
}
