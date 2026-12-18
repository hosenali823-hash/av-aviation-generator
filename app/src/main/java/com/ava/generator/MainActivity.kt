
package com.ava.generator

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            GeneratorScreen()
        }
    }
}

@Composable
fun GeneratorScreen() {
    val activity = LocalContext.current as ComponentActivity

    var adminKey by remember { mutableStateOf("") }
    var adminVerified by remember { mutableStateOf(false) }
    var status by remember {
        mutableStateOf("Generator Admin Key দিয়ে প্রবেশ করুন")
    }
    var users by remember { mutableStateOf("") }
    var publishedData by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    val baseUrl =
        "https://av-aviation-generator.hosenali823.workers.dev"

    fun request(
        path: String,
        method: String = "GET",
        body: String? = null,
        admin: String? = null
    ): String {
        val connection =
            URL(baseUrl + path).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = method
            connection.connectTimeout = 15000
            connection.readTimeout = 20000
            connection.doInput = true

            connection.setRequestProperty(
                "Content-Type",
                "application/json"
            )

            if (admin != null) {
                connection.setRequestProperty(
                    "X-Generator-Admin-Key",
                    admin
                )
            }

            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use {
                    it.write(body.toByteArray(Charsets.UTF_8))
                }
            }

            val code = connection.responseCode

            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            }

            val response = stream?.bufferedReader()?.use {
                it.readText()
            } ?: ""

            if (code !in 200..299) {
                throw Exception("HTTP $code: $response")
            }

            return response

        } finally {
            connection.disconnect()
        }
    }

    MaterialTheme {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "AV Aviation Generator",
                style = MaterialTheme.typography.headlineSmall
            )

            if (!adminVerified) {

                OutlinedTextField(
                    value = adminKey,
                    onValueChange = { adminKey = it },
                    label = { Text("Generator Admin Key") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Button(
                    enabled = !loading && adminKey.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        loading = true
                        status = "Admin Access যাচাই হচ্ছে..."

                        val enteredKey = adminKey.trim()

                        thread {
                            try {
                                val result = request(
                                    path = "/api/admin/check",
                                    method = "POST",
                                    body = "{}",
                                    admin = enteredKey
                                )

                                val json = JSONObject(result)

                                if (!json.optBoolean("success", false)) {
                                    throw Exception(
                                        json.optString(
                                            "message",
                                            "Admin authentication failed"
                                        )
                                    )
                                }

                                activity.runOnUiThread {
                                    adminKey = enteredKey
                                    adminVerified = true
                                    status = "Admin Access সফল হয়েছে"
                                    loading = false
                                }

                            } catch (e: Exception) {
                                activity.runOnUiThread {
                                    status =
                                        "Access Error: ${e.message}"
                                    loading = false
                                }
                            }
                        }
                    }
                ) {
                    Text("Admin Login")
                }

            } else {

                Text(
                    "Admin Dashboard",
                    style = MaterialTheme.typography.titleLarge
                )

                Button(
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        loading = true
                        status = "Users লোড হচ্ছে..."

                        thread {
                            try {
                                val result = request(
                                    path = "/api/admin/users",
                                    admin = adminKey
                                )

                                activity.runOnUiThread {
                                    users = result
                                    status = "Users তালিকা লোড হয়েছে"
                                    loading = false
                                }

                            } catch (e: Exception) {
                                activity.runOnUiThread {
                                    status =
                                        "Users Error: ${e.message}"
                                    loading = false
                                }
                            }
                        }
                    }
                ) {
                    Text("Load Generator Users")
                }

                if (users.isNotEmpty()) {
                    Text(
                        "Users:",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(users)
                }

                Button(
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        loading = true
                        status = "Published Data লোড হচ্ছে..."

                        thread {
                            try {
                                val result = request(
                                    path = "/api/admin/published-data",
                                    admin = adminKey
                                )

                                activity.runOnUiThread {
                                    publishedData = result
                                    status = "Published Data লোড হয়েছে"
                                    loading = false
                                }

                            } catch (e: Exception) {
                                activity.runOnUiThread {
                                    status =
                                        "Data Error: ${e.message}"
                                    loading = false
                                }
                            }
                        }
                    }
                ) {
                    Text("Load Published Data")
                }

                if (publishedData.isNotEmpty()) {
                    Text(
                        "Published Data:",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(publishedData)
                }

                Button(
                    enabled = !loading,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        adminVerified = false
                        adminKey = ""
                        users = ""
                        publishedData = ""
                        status = "Admin Login করুন"
                    }
                ) {
                    Text("Logout")
                }
            }

            if (loading) {
                CircularProgressIndicator()
            }

            Text(status)
        }
    }
}
