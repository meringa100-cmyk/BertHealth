package nl.berthealth.bridge
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.*
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.time.TimeRangeFilter
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.time.ZoneId
import android.os.Handler
import android.os.Looper

class MainActivity : ComponentActivity() {
 private val permissions=setOf(HealthPermission.getReadPermission(HeartRateRecord::class),HealthPermission.getReadPermission(StepsRecord::class),HealthPermission.getReadPermission(OxygenSaturationRecord::class),HealthPermission.getReadPermission(SleepSessionRecord::class),HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class))
 private lateinit var client:HealthConnectClient
 private lateinit var web:WebView
 private val handler=Handler(Looper.getMainLooper())
 private var pageReady=false
 private val refreshTask=object:Runnable{override fun run(){if(!isFinishing&&pageReady)readHealthData();handler.postDelayed(this,15*60*1000L)}}
 private val permissionLauncher=registerForActivityResult(PermissionController.createRequestPermissionResultContract()){granted->if(granted.isNotEmpty())readHealthData()else sendStatus("Geef toestemming voor de gegevens die je wilt zien.")}
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);web=WebView(this);web.settings.javaScriptEnabled=true;web.settings.domStorageEnabled=true;web.webViewClient=object:WebViewClient(){override fun onPageFinished(view:WebView?,url:String?){pageReady=true;connectHealth()}};web.addJavascriptInterface(HealthBridge(),"BertHealth");web.loadUrl("file:///android_asset/index.html");setContentView(web)}
 override fun onResume(){super.onResume();if(pageReady)connectHealth();handler.removeCallbacks(refreshTask);handler.postDelayed(refreshTask,15*60*1000L)}
 override fun onPause(){handler.removeCallbacks(refreshTask);super.onPause()}
 private inner class HealthBridge{@JavascriptInterface fun refresh(){runOnUiThread{connectHealth()}}}
 private fun connectHealth(){if(HealthConnectClient.getSdkStatus(this)!=HealthConnectClient.SDK_AVAILABLE){sendStatus("Health Connect ontbreekt. Installeer of werk het bij via Google Play.");return};client=HealthConnectClient.getOrCreate(this);lifecycleScope.launch{try{val granted=client.permissionController.getGrantedPermissions();if(!granted.containsAll(permissions)){sendStatus("Eenmalig toestemming vragen voor Samsung Health-gegevens…");permissionLauncher.launch(permissions)}else readHealthData()}catch(e:Exception){sendStatus("Health Connect: ${e.message}")}}}
 private fun sendStatus(message:String){if(::web.isInitialized)web.evaluateJavascript("window.setNativeStatus && window.setNativeStatus(${JSONObject.quote(message)})",null)}
 private fun readHealthData(){lifecycleScope.launch{try{sendStatus("Gegevens automatisch ophalen…");val end=Instant.now();val range=TimeRangeFilter.between(end.minus(36,ChronoUnit.HOURS),end);val granted=client.permissionController.getGrantedPermissions();val metrics=JSONObject()
 val hp=HealthPermission.getReadPermission(HeartRateRecord::class);if(hp in granted){client.readRecords(ReadRecordsRequest(HeartRateRecord::class,timeRangeFilter=range)).records.flatMap{it.samples}.maxByOrNull{it.time}?.let{metrics.put("heartRate",it.beatsPerMinute.toInt())}}
 val op=HealthPermission.getReadPermission(OxygenSaturationRecord::class);if(op in granted){client.readRecords(ReadRecordsRequest(OxygenSaturationRecord::class,timeRangeFilter=range)).records.maxByOrNull{it.time}?.let{metrics.put("spo2",it.percentage.value)}}
 val sp=HealthPermission.getReadPermission(StepsRecord::class);if(sp in granted){val z=ZoneId.systemDefault();val day=end.atZone(z).toLocalDate().atStartOfDay(z).toInstant();val total=client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL),TimeRangeFilter.between(day,end)))[StepsRecord.COUNT_TOTAL];if(total!=null)metrics.put("steps",total)}
 val slp=HealthPermission.getReadPermission(SleepSessionRecord::class);if(slp in granted){client.readRecords(ReadRecordsRequest(SleepSessionRecord::class,timeRangeFilter=range)).records.maxByOrNull{it.endTime}?.let{metrics.put("sleepHours",String.format(java.util.Locale.US,"%.1f",Duration.between(it.startTime,it.endTime).toMinutes()/60.0).toDouble())}}
 val vp=HealthPermission.getReadPermission(HeartRateVariabilityRmssdRecord::class);if(vp in granted){client.readRecords(ReadRecordsRequest(HeartRateVariabilityRmssdRecord::class,timeRangeFilter=range)).records.maxByOrNull{it.time}?.let{metrics.put("hrv",it.heartRateVariabilityMillis)}}
 val data=JSONObject().put("metrics",metrics).put("updatedAt",end.toString()).put("source","Samsung Health via Health Connect");web.evaluateJavascript("window.applyHealthData && window.applyHealthData(${JSONObject.quote(data.toString())})",null)
 }catch(e:Exception){sendStatus("Ophalen mislukt: ${e.message}")}}}
 override fun onDestroy(){handler.removeCallbacks(refreshTask);if(::web.isInitialized){web.removeJavascriptInterface("BertHealth");web.destroy()};super.onDestroy()}
}