package com.example.offlinefaceswap

import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.opencv.android.OpenCVLoader

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OpenCVLoader.initLocal()

        setContent {
            MaterialTheme {
                FaceSwapScreen()
            }
        }
    }
}

@Composable
fun FaceSwapScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val swapper = remember { FaceSwapper(context) }

    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var targetBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var resultBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isProcessing by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    fun uriToBitmap(uri: Uri): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
            decoder.isMutableRequired = true
        }
    }

    val pickSource = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let {
            sourceBitmap = uriToBitmap(it)
            statusMessage = null
        }
    }

    val pickTarget = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let {
            targetBitmap = uriToBitmap(it)
            statusMessage = null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Offline Face Swap", style = MaterialTheme.typography.headlineMedium)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { pickSource.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                ) {
                    Text(if (sourceBitmap == null) "1. Source Face" else "Change Source")
                }
                sourceBitmap?.let {
                    Spacer(Modifier.height(6.dp))
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = "Source Preview",
                        modifier = Modifier.height(100.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Button(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { pickTarget.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                ) {
                    Text(if (targetBitmap == null) "2. Target Photo" else "Change Target")
                }
                targetBitmap?.let {
                    Spacer(Modifier.height(6.dp))
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = "Target Preview",
                        modifier = Modifier.height(100.dp)
                    )
                }
            }
        }

        Button(
            modifier = Modifier.fillMaxWidth(),
            enabled = sourceBitmap != null && targetBitmap != null && !isProcessing,
            onClick = {
                isProcessing = true
                statusMessage = null
                scope.launch {
                    val swapped = withContext(Dispatchers.Default) {
                        swapper.swapFaces(sourceBitmap!!, targetBitmap!!)
                    }
                    resultBitmap = swapped
                    isProcessing = false
                    if (swapped == null) {
                        statusMessage = "Could not detect a clear face in one of the photos."
                    }
                }
            }
        ) {
            if (isProcessing) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(Modifier.width(8.dp))
                Text("Swapping Offline...")
            } else {
                Text("Swap Faces")
            }
        }

        statusMessage?.let {
            Text(text = it, color = MaterialTheme.colorScheme.primary)
        }

        resultBitmap?.let { bitmap ->
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Swapped Result",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )

            Button(
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary),
                onClick = {
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            GallerySaver.saveBitmapToGallery(context, bitmap)
                        }
                        statusMessage = if (saved) {
                            "Saved to Pictures/FaceSwap!"
                        } else {
                            "Failed to save image."
                        }
                    }
                }
            ) {
                Text("Save to Gallery")
            }
        }
    }
}
