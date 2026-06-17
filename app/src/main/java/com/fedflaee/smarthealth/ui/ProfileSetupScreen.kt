package com.fedflaee.smarthealth.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.FirebaseFirestore
import android.util.Log

@Composable
fun ProfileSetupScreen(
    email: String,
    name: String,
    onSaveClick: (String, String) -> Unit
) {

    var height by remember { mutableStateOf("") }
    var weight by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center
    ) {

        Text(
            text = "Enter Your Details",
            style = MaterialTheme.typography.headlineMedium
        )

        Spacer(modifier = Modifier.height(20.dp))

        OutlinedTextField(
            value = height,
            onValueChange = { height = it },
            label = { Text("Height (cm)") },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value = weight,
            onValueChange = { weight = it },
            label = { Text("Weight (kg)") },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = {

                if (height.isBlank() || weight.isBlank()) return@Button

                val db = FirebaseFirestore.getInstance()

                val profile = hashMapOf(
                    "email" to email,
                    "name" to name,
                    "height" to height,
                    "weight" to weight
                )

                if (email.isNotBlank()) {

                    db.collection("users")
                        .document(email)
                        .set(profile)
                        .addOnSuccessListener {

                            Log.d("PROFILE", "Profile saved successfully")

                            onSaveClick(height, weight)

                        }
                        .addOnFailureListener {

                            Log.e("PROFILE", "Error saving profile")

                        }

                } else {

                    Log.e("PROFILE", "Email is empty, skipping Firestore save")

                    onSaveClick(height, weight)
                }

            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Save Profile")
        }
    }
}