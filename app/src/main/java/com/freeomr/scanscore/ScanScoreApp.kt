package com.freeomr.scanscore

import android.app.Application
import com.freeomr.scanscore.data.local.ScanScoreDatabase
import com.freeomr.scanscore.data.local.ScanScoreRepository

class ScanScoreApp : Application() {
    val database: ScanScoreDatabase by lazy { ScanScoreDatabase.getInstance(this) }
    val repository: ScanScoreRepository by lazy { ScanScoreRepository(this, database) }
}
