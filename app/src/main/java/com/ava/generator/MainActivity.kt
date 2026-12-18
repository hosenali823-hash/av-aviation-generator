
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
    var status by remember { mutableStateOf("Generator Admin Key দিয়ে প্রবেশ করুন") }
    var users by remember { mutableStateOf("") }
    var publishedData by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }

    val baseUrl =
        "https://av-aviation-generator.hosenali823.workers.dev"
    
fun request(
    path: String,
    method: String = "GET",
    body: String? = null,
    admin: String? = null,
    buildKey: String? = null
): String {
    val connection = URL(
        "https://av-aviation-generator.hosenali823.workers.dev$path"
    ).openConnection() as HttpURLConnection

    try {
        connection.requestMethod = method
        connection.connectTimeout = 15000
        connection.readTimeout = 15000
        connection.doInput = true

        connection.setRequestProperty(
            "Content-Type", "application/json"
        )

        if (admin != null) {
            connection.setRequestProperty(
                "X-Generator-Admin-Key", admin
            )
        }

        if (buildKey != null) {
            connection.setRequestProperty(
                "X-Generator-Key", buildKey
            )
        }

        if (body != null) {
            connection.doOutput = true
            connection.outputStream.use {
                it.write(body.toByteArray(Charsets.UTF_8))
            }
        }

        val responseCode = connection.responseCode
        val stream = if (responseCode in 200..299) {
            connection.inputStream
        } else {
            connection.errorStream
        }

        return stream?.bufferedReader()?.use {
            it.readText()
        } ?: "HTTP Error: $responseCode"

    } finally {
        connection.disconnect()
    }
}


        val responseCode = connection.responseCode
        val stream = if (responseCode in 200..299) {
            connection.inputStream
        } else {
            connection.errorStream
        }

        return stream?.bufferedReader()?.use {
            it.readText()
        } ?: "HTTP Error: $responseCode"

    } finally {
        connection.disconnect()
    }
}

        val connection =
            URL(baseUrl + path).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = method
            connection.connectTimeout = 20000
            connection.readTimeout = 30000

            if (body != null) {
                connection.setRequestProperty(
                    "Content-Type", "application/json"
                )
                connection.doOutput = true
                connection.outputStream.use {
                    it.write(body.toByteArray(Charsets.UTF_8))
                }
            }

            if (admin != null) {
                connection.setRequestProperty(
                    "X-Generator-Admin-Key", admin
                )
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
                    onClick = {
                        loading = true
                        status = "Admin Access যাচাই হচ্ছে..."

                        thread {
                            try {
                                val result = request(
                                    path = "/api/admin/check",
                                    method = "POST",
                                    body = "{}",
                                    admin = adminKey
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
                                    adminVerified = true
                                    status = "Admin Access সফল হয়েছে"
                                    loading = false
                                }
                            } catch (e: Exception) {
                                activity.runOnUiThread {
                                    status = "Access Error: ${e.message}"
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
                                    status = "Users Error: ${e.message}"
                                    loading = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Load Generator Users")
                }

                if (users.isNotEmpty()) {
                    Text("Users:")
                    Text(users)
                }

                Button(
                    enabled = !loading,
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
                                    status = "Data Error: ${e.message}"
                                    loading = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Load Published Data")
                }

                if (publishedData.isNotEmpty()) {
                    Text("Published Data:")
                    Text(publishedData)
                }

                Button(
                    enabled = !loading,
                    onClick = {
                        adminVerified = false
                        adminKey = ""
                        users = ""
                        publishedData = ""
                        status = "Admin Login করুন"
                    },
                    modifier = Modifier.fillMaxWidth()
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
