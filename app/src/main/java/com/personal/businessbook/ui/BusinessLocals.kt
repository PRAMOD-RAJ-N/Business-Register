package com.personal.businessbook.ui

import androidx.compose.runtime.staticCompositionLocalOf

/** Name of the open business, for titles and PDF headers. */
val LocalBusinessName = staticCompositionLocalOf { "Daily Notes" }

/** Months kept by the open business; limits the date pickers. */
val LocalKeepMonths = staticCompositionLocalOf { com.personal.businessbook.domain.Retention.DEFAULT_MONTHS }
