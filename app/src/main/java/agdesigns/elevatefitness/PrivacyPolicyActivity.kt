package agdesigns.elevatefitness

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import agdesigns.elevatefitness.utils.Log
import androidx.activity.ComponentActivity
import androidx.core.net.toUri

class PrivacyPolicyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = "https://github.com/alessioGalatolo/PerfectGymCoach/blob/main/PRIVACY_POLICY.md"
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (e: ActivityNotFoundException) {
            // opened by Health Connect: without a browser there is nothing to show
            Log.e("PrivacyPolicyActivity", "No browser to show the privacy policy", e)
        }
        finish()
    }
}