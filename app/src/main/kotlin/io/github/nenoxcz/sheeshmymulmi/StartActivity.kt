package io.github.nenoxcz.sheeshmymulmi

import android.app.Activity
import android.os.Bundle

class StartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DotsService.start(this)
        finish()
    }
}
