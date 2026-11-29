package com.kisanmitra.pro

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION) {
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            var fullBody = ""
            var sender = ""
            for (sms in messages) {
                sender = sms.originatingAddress ?: ""
                fullBody += sms.messageBody
            }

            if (fullBody.contains("[KISAN MITRA]", ignoreCase = true) ||
                fullBody.contains("PUMP", ignoreCase = true) ||
                fullBody.contains("MAINS", ignoreCase = true)) {

                val updateIntent = Intent("KISAN_MITRA_SMS_UPDATE")
                updateIntent.putExtra("sender", sender)
                updateIntent.putExtra("body", fullBody)
                context.sendBroadcast(updateIntent)
            }
        }
    }
}
