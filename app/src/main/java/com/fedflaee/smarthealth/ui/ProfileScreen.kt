package com.fedflaee.smarthealth.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.height

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fedflaee.smarthealth.data.UserProfileEntity
import kotlin.toString
import com.google.firebase.auth.FirebaseAuth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack

@Composable
fun ProfileScreen(
    profile: UserProfileEntity,
    onSaveClick: (String, Float, Float) -> Unit,
    onBackClick: () -> Unit
){

    val firebaseUser = FirebaseAuth.getInstance().currentUser

    val userName = firebaseUser?.displayName ?: profile.name
    val userEmail = firebaseUser?.email ?: profile.email
    var isEditing by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(profile.name) }
    var height by remember { mutableStateOf(profile.height.toString()) }
    var weight by remember { mutableStateOf(profile.weight.toString()) }
    val letter = userName.firstOrNull()?.uppercase() ?: "U"

    Column(

        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {

            IconButton(onClick = { onBackClick() }) {

                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back"
                )
            }

        }

        Spacer(modifier = Modifier.height(20.dp))

        Box(
            contentAlignment = Alignment.Center
        ) {

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(120.dp)
            ) {

                Box(
                    contentAlignment = Alignment.Center
                ) {

                    Text(
                        text = letter,
                        fontSize = 42.sp,
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        Text(
            text = userName,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = userEmail,
            fontSize = 14.sp,
            color = Color.Gray
        )

        Spacer(modifier = Modifier.height(8.dp))

        Spacer(modifier = Modifier.height(30.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            elevation = CardDefaults.cardElevation(4.dp)
        ) {

            Column(
                modifier = Modifier.padding(20.dp)
            ) {

                if (isEditing) {

                    OutlinedTextField(
                        value = height,
                        onValueChange = { height = it },
                        label = { Text("Height (cm)") }
                    )

                } else {

                    Text(
                        text = "Height: ${profile.height} cm",
                        fontSize = 16.sp
                    )

                }

                Spacer(modifier = Modifier.height(10.dp))

                if (isEditing) {

                    OutlinedTextField(
                        value = weight,
                        onValueChange = { weight = it },
                        label = { Text("Weight (kg)") }
                    )

                } else {

                    Text(
                        text = "Weight: ${profile.weight} kg",
                        fontSize = 16.sp
                    )

                }
            }
        }

        Spacer(modifier = Modifier.height(30.dp))



        if (!isEditing) {

            Button(
                onClick = { isEditing = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Edit Profile")
            }

        } else {

            Button(
                onClick = {
                    onSaveClick(
                        name,
                        height.toFloat(),
                        weight.toFloat()
                    )
                    isEditing = false
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Save")
            }

        }
    }

}