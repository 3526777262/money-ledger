package com.yangtang.moneyledger

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.room.Room
import com.yangtang.moneyledger.data.AppDatabase
import com.yangtang.moneyledger.data.Rates
import com.yangtang.moneyledger.data.Repo
import com.yangtang.moneyledger.service.Guard
import com.yangtang.moneyledger.service.GuardService
import com.yangtang.moneyledger.service.Notify
import com.yangtang.moneyledger.service.ShotCapture
import com.yangtang.moneyledger.service.Update
import kotlinx.coroutines.launch

class App : Application() {

    companion object {
        lateinit var ctx: Context
        lateinit var db: AppDatabase
        lateinit var repo: Repo
        lateinit var prefs: SharedPreferences
    }

    override fun onCreate() {
        super.onCreate()
        ctx = this
        prefs = getSharedPreferences("money-ledger", MODE_PRIVATE)
        db = Room.databaseBuilder(this, AppDatabase::class.java, "ledger.db")
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3)
            .build()
        repo = Repo(db, prefs)
        Rates.loadCache(prefs)
        Notify.ensureChannels(this)
        if (Guard.enabled(this)) GuardService.start(this)
        ShotCapture.sync(this)
        repo.scope.launch {
            repo.seed()
            Rates.refresh(prefs)
            Update.check(this@App)
        }
    }
}