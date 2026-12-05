package com.example

import android.app.Application
import com.example.di.TempMailAppContainer

class TempMailApplication : Application() {
  lateinit var container: TempMailAppContainer
    private set

  override fun onCreate() {
    super.onCreate()
    container = TempMailAppContainer(this)
  }
}
