package com.example.litterbug

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Bundle
import android.util.Log
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.example.litterbug.ui.theme.LitterBugTheme
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket

class MainActivity : ComponentActivity() {
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private lateinit var imageView: ImageView

    private final var ip: String = "127.0.0.1"
    private final var port: Int = 12000

    // 1. Register the permission callback
    private val locationPermissionRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        when {
            permissions.getOrDefault(Manifest.permission.ACCESS_FINE_LOCATION, false) -> {
//                sendLocationData() // Precise location granted
            }

            permissions.getOrDefault(Manifest.permission.ACCESS_COARSE_LOCATION, false) -> {
//                sendLocationData() // Approximate location granted
            }

            else -> {
                Toast.makeText(this, "Location permission denied", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            LitterBugTheme {
                DiceRollerApp()
            }
        }

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        checkLocationPermission()
    }

    private fun checkLocationPermission() {
        val hasFine = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

//        if (hasFine) {
//            sendLocationData()
//        } else {
//            // Launch the system permission prompt
//            locationPermissionRequest.launch(
//                arrayOf(
//                    Manifest.permission.ACCESS_FINE_LOCATION,
//                    Manifest.permission.ACCESS_COARSE_LOCATION
//                )
//            )
//        }
    }

    @SuppressLint("MissingPermission")
    private fun sendLocationData(sliderPosition: Float) {
        Log.d("LocationDebug", "1. Starting location fetch")
        val cancellationTokenSource = CancellationTokenSource()

        // 3. Fetch the last known location
        fusedLocationClient.getCurrentLocation(
            Priority.PRIORITY_HIGH_ACCURACY,
            cancellationTokenSource.token
        ).addOnSuccessListener { location ->
            if (location != null) {
                val lat = location.latitude
                val lon = location.longitude
                Log.d("Location Debug", "Lat: $lat, Lon: $lon")

                lifecycleScope.launch(Dispatchers.IO) {
                    sendMessageToServer(ip, port, "INFORM $lat $lon $sliderPosition", false)
                }

            } else {
                Log.d("Location Debug", "Location is null. Turn on GPS or open Maps first.")
            }
        }
        .addOnFailureListener { exception ->
            Log.e("LocationDebug", "3. Failed with error: ${exception.message}")
        }
    }

    @Preview
    @Composable
    fun DiceRollerApp() {
        DiceWithButtonAndImage(
            modifier = Modifier
                .fillMaxSize()
                .wrapContentSize(Alignment.Center)
        )
    }

    @Composable
    fun DiceWithButtonAndImage(modifier: Modifier = Modifier) {

        // 1. State variable to hold the downloaded Bitmap
        var downloadedBitmap by remember { mutableStateOf<Bitmap?>(null) }
        var sliderPosition by remember { mutableFloatStateOf(0.0f) }

        Column(
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {

            // 2. Display the Image composable when the Bitmap is not null
            downloadedBitmap?.let { bitmap ->
                Image(
                    bitmap = bitmap.asImageBitmap(), // Converts Android Bitmap to Compose ImageBitmap
                    contentDescription = "Server Image",
                    modifier = Modifier
                        .size(400.dp)
                        .padding(bottom = 16.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))
            }

            Button(
                onClick = {
                    // 3. Launch network request on Dispatchers.IO
//                    coroutineScope.launch(Dispatchers.IO) {
//                    val result = sendMessageToServer("10.0.2.2", 12000, "GET", true)
                    lifecycleScope.launch {
                        val result = sendMessageToServer(ip, port, "GET", true)

                        // 4. Update state back on Main thread (triggers UI refresh)
                        withContext(Dispatchers.Main) {
                            if (result != null) {
                                downloadedBitmap = result
                            }
                        }
                    }
                }
            ) {
                Text("Get")
            }

            Spacer(modifier = Modifier.height(16.dp))


            Button(onClick = { sendLocationData(sliderPosition) }) {
                Text("Inform")
            }

            Slider(
                value = sliderPosition,
                onValueChange = { sliderPosition = it },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.secondary,
                    activeTrackColor = MaterialTheme.colorScheme.secondary,
                    inactiveTrackColor = MaterialTheme.colorScheme.secondaryContainer,
                ),
                steps = 3,
                valueRange = 0f..4f
            )
            Text(text = sliderPosition.toString())
        }
    }

    private suspend fun sendMessageToServer(
        ip: String,
        port: Int,
        message: String,
        fetchImage: Boolean
    ): Bitmap? = withContext(Dispatchers.IO) {
        var bitmap: Bitmap? = null
        try {
            Log.d("Server Connection", "Entered Coroutine")

            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), 5000)
                Log.d("Server Connection", "Established connection")

                // 1. Wrap streams in DataInputStream and DataOutputStream
                val input = DataInputStream(socket.getInputStream())
                val output = DataOutputStream(socket.getOutputStream())

                // 2. readUTF() reads ONLY the exact string sent by Java's writeUTF() without blocking for EOF
                val response = input.readUTF()
                Log.d("Server Connection", "Server said: $response")

                if (response != "rdy") {
                    throw Exception("Unexpected server response: $response")
                }

                // 3. writeUTF() prepends the 2-byte length header that Java's readUTF() expects
                output.writeUTF(message)
                output.flush()
                Log.d("Server Connection", "Wrote message")

                // 4. Read the bitmap if requested
                if (fetchImage) {
                    bitmap = fetchBitmapFromSocket(socket)
                    Log.d("Server Connection", "Fetched")
                }

                // 5. Read the final UTF response
                val response2 = input.readUTF()
                Log.d("Server Connection", "Response 2: $response2")
            } // <-- Socket closes safely here after all reads and writes finish

        } catch (e: Exception) {
            Log.e("Server Error", "Failed: ${e.message}", e)
        }
        bitmap
    }

    // Helper function to fetch the raw Bitmap
    private fun fetchBitmapFromSocket(socket : Socket): Bitmap? {
        return try {
            val dataInputStream = DataInputStream(socket.getInputStream())

            // 1. Read the 4-byte integer representing the image size
            val imageLength = dataInputStream.readUTF().toInt()
            if (imageLength <= 0) return null

            // 2. Read ONLY that exact number of bytes into a buffer
            val imageBytes = ByteArray(imageLength)
            dataInputStream.readFully(imageBytes)

            // 3. Decode the Bitmap from the exact byte array (leaves text untouched in the stream)
            BitmapFactory.decodeByteArray(imageBytes, 0, imageLength)
        } catch (e: Exception) {
            Log.e("Server Error", "Bitmap decode failed: ${e.message}", e)
            null
        }
    }
}
