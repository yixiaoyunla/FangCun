package com.haoren.focusmode.platform

import android.content.Context
import android.net.Uri

fun zenConditionUri(context: Context, modeId: String): Uri =
    Uri.Builder()
        .scheme("content")
        .authority("${context.packageName}.zen")
        .appendPath("condition")
        .appendPath(modeId)
        .build()
