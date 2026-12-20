package com.vaultscope.client.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager

/**
 * Debug builds only: runs the account check now, for testing notifications from a shell:
 * `adb shell am broadcast -n com.vaultscope.client/.notify.CheckNowReceiver`
 * Only callers holding DUMP (adb) can send it.
 */
class CheckNowReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WorkManager.getInstance(context).enqueue(OneTimeWorkRequestBuilder<AccountWatch.Worker>().build())
    }
}
