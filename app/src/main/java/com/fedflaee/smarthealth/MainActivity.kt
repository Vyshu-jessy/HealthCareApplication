package com.fedflaee.smarthealth

import android.Manifest
import com.fedflaee.smarthealth.ui.HealthTabs
import com.fedflaee.smarthealth.security.ServerVerification
import android.bluetooth.le.*
import android.annotation.SuppressLint
import android.bluetooth.*
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import com.google.firebase.auth.FirebaseAuth

import kotlinx.coroutines.withContext
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException

import android.content.pm.PackageManager
import android.os.*
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fedflaee.smarthealth.data.AppDatabase
import com.fedflaee.smarthealth.data.UserProfileEntity
import com.fedflaee.smarthealth.ui.*
import com.fedflaee.smarthealth.ui.theme.SmartHealthTheme
import com.fedflaee.smarthealth.utils.*
import com.fedflaee.smarthealth.viewmodel.HealthViewModel
import java.util.UUID
import com.fedflaee.smarthealth.utils.FLOrchestrator
import kotlinx.coroutines.launch
class MainActivity : ComponentActivity() {


    private lateinit var googleSignInClient: GoogleSignInClient
    private var showRegister by mutableStateOf(false)
    private var showProfileSetup by mutableStateOf(false)
    private var showDashboard by mutableStateOf(false)

    private val permissionRequestCode = 101
    private lateinit var bluetoothAdapter: BluetoothAdapter
    private var bluetoothGatt: BluetoothGatt? = null

    private val hrServiceUuid =
        UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    private val hrCharUuid =
        UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    private val cccdUuid =
        UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private val heartRateState = mutableStateOf(0)
    private val latitudeState = mutableStateOf(0.0)
    private val longitudeState = mutableStateOf(0.0)

    override fun onCreate(savedInstanceState: Bundle?) {

        super.onCreate(savedInstanceState)
        Log.e("TEST_LOG", "MainActivity started")
        val currentUser = FirebaseAuth.getInstance().currentUser


        if (currentUser != null) {
            Log.d("GOOGLE_LOGIN", "User already logged in: ${currentUser.email}")
        }



        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestIdToken(getString(R.string.default_web_client_id))
            .build()

        googleSignInClient = GoogleSignIn.getClient(this, gso)

        googleSignInClient = GoogleSignIn.getClient(this, gso)
        val taKey = ServerVerification.loadTAPublicKey(this)
        Log.d("SECURITY", "TA Public Key Loaded")


        requestPermissionsIfNeeded()
        LocationUtils.init(this)

        Log.d("DEVICE_ID", DeviceIdUtils.getDeviceId(this))
        var registrationComplete by mutableStateOf(true)

//        ApiClient.verifyServer(this) { valid ->
//
//            Log.d("SECURITY_DEBUG", "verifyServer returned: $valid")
//
//            if (valid) {
//
//                runOnUiThread {
//                    ApiClient.registerDevice(this)
//                }
//
//            } else {
//
//                Log.e("SECURITY", "Server verification failed")
//
//            }
//        }


        ApiClient.verifyServer(this) { isValid ->
            if (!isValid) {
                Log.e("MAIN", "Server verification failed — aborting registration")
                return@verifyServer
            }

            ApiClient.registerDevice(this) {
                // onSuccess: registration complete, JWT + AES key are saved.
                // Now kick off the FL pipeline on the IO thread.
                lifecycleScope.launch {
                    FLOrchestrator.startFLPipeline(this@MainActivity)
                }
            }
        }

        val signInLauncher =
            registerForActivityResult(
                androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
            ) { result ->

                val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)

                try {
                    val account = task.getResult(ApiException::class.java)

                    Log.d("GOOGLE_LOGIN", "Account: ${account.email}, idToken length: ${account.idToken?.length ?: "NULL"}")
                    if (account.idToken == null) {
                        Log.e("GOOGLE_LOGIN", "idToken null despite webClientId - check google-services.json/SHA1")

                    }

                    val credential = com.google.firebase.auth.GoogleAuthProvider
                        .getCredential(account.idToken, null)

                    FirebaseAuth.getInstance()
                        .signInWithCredential(credential)
                        .addOnCompleteListener(this) { authTask ->

                            if (authTask.isSuccessful) {

                                val firebaseUser = FirebaseAuth.getInstance().currentUser

                                Log.d(
                                    "FIREBASE_USER",
                                    "Firebase user = ${firebaseUser?.displayName} ${firebaseUser?.email}"
                                )

                                showRegister = false
                                showProfileSetup = true

                            } else {

                                Log.e("FIREBASE_LOGIN", "Firebase authentication failed")
                            }
                        }

                    val firebaseUser = FirebaseAuth.getInstance().currentUser

                    Log.d(
                        "GOOGLE_LOGIN",
                        "User: ${firebaseUser?.displayName} Email: ${firebaseUser?.email}"
                    )
                    val firebaseAuth = FirebaseAuth.getInstance()



                    if (firebaseUser != null) {
                        Log.d("FIREBASE_USER", "Firebase user = ${firebaseUser.displayName} ${firebaseUser.email}")
                    } else {
                        Log.d("FIREBASE_USER", "Firebase user is NULL")
                    }


                    Log.d("GOOGLE_LOGIN", "Login success")
                    showRegister = false
                    showProfileSetup = true

                    lifecycleScope.launch {

                        val db = AppDatabase.getDatabase(this@MainActivity)
                        val profile = db.userProfileDao().getProfile()

                        runOnUiThread {

                            if (profile == null) {

                                // First time login → ask height & weight
                                showRegister = false
                                showProfileSetup = true

                            } else {

                                // Returning user → go to dashboard
                                showRegister = false
                                showDashboard = true
                            }
                        }
                    }

                } catch (e: ApiException) {
                    Log.e("GOOGLE_LOGIN", "Login failed")
                    Log.e(
                        "GOOGLE_LOGIN",
                        "Login failed, statusCode=${e.statusCode}, message=${e.localizedMessage}",
                        e
                    )
                }
            }
        setContent {
            SmartHealthTheme {

                val db = AppDatabase.getDatabase(this)
                val userProfileDao = db.userProfileDao()

                var showIntro by remember { mutableStateOf(true) }
                var showWelcome by remember { mutableStateOf(false) }



                when {

                    showIntro -> {
                        IntroScreen {
                            showIntro = false
                            showWelcome = true
                        }
                    }

                    showWelcome -> {
                        WelcomeScreen(
                            onGetStartedClick = {

                                lifecycleScope.launch {

                                    val profile = userProfileDao.getProfile()
                                    Log.d("PROFILE", "Loaded profile: $profile")

                                    showWelcome = false

                                    if (profile != null) {

                                        showDashboard = true

                                    } else {

                                        showRegister = true
                                    }
                                }
                            }
                        )
                    }

                    showRegister -> {

                        GoogleLoginScreen(
                            onGoogleLoginClick = {

                                val signInIntent = googleSignInClient.signInIntent
                                signInLauncher.launch(signInIntent)

                            }
                        )

                    }




                    showProfileSetup -> {

                        ProfileSetupScreen(
                            email = FirebaseAuth.getInstance().currentUser?.email ?: "",
                            name = FirebaseAuth.getInstance().currentUser?.displayName ?: ""
                        ) { height, weight ->

                            lifecycleScope.launch(Dispatchers.IO) {
                                val h = height.toIntOrNull() ?: 0
                                val w = weight.toIntOrNull() ?: 0

                                val firebaseUser = FirebaseAuth.getInstance().currentUser

                                val profile = UserProfileEntity(
                                    name = firebaseUser?.displayName ?: "User",
                                    email = firebaseUser?.email ?: "",
                                    height = h,
                                    weight = w
                                )

                                Log.d("PROFILE_DEBUG", "Saving Profile -> Name=${profile.name} Height=${profile.height} Weight=${profile.weight}")

                                userProfileDao.insertProfile(profile)

                                Log.d("PROFILE", "Profile saved successfully")

                                withContext(Dispatchers.Main) {
                                    showProfileSetup = false
                                    showDashboard = true
                                }
                            }
                        }
                    }
                    showDashboard -> {

                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background
                        ) {

                            val healthViewModel: HealthViewModel = viewModel()
                            LaunchedEffect(Unit) {

                                Log.d("SIMULATION", "Starting simulator")
                                healthViewModel.startSimulation(this@MainActivity)

                                Log.d("FL_FLOW", "Starting FL sending pipeline")
                                healthViewModel.startSending(this@MainActivity)

                            }

                            var userProfile by remember { mutableStateOf<UserProfileEntity?>(null) }

                            LaunchedEffect(Unit) {

                                val profile = userProfileDao.getProfile()
                                Log.d("PROFILE_DEBUG", "Loaded Profile -> $profile")
                                userProfile = profile
                            }

                            HealthTabs(
                                liveHr = heartRateState.value,
                                latitude = latitudeState.value,
                                longitude = longitudeState.value,
                                healthViewModel = healthViewModel,
                                profile = userProfile,
                                onProfileUpdated = { updated ->
                                    userProfile = updated
                                }
                            )
                        }
                    }



                    else -> {
                        Surface(
                            modifier = Modifier.fillMaxSize(),
                            color = MaterialTheme.colorScheme.background
                        ) {

                            val healthViewModel: HealthViewModel = viewModel()
                            var userProfile by remember { mutableStateOf<UserProfileEntity?>(null) }
                            LaunchedEffect(Unit) {

                                lifecycleScope.launch(Dispatchers.IO) {

                                    val profile = userProfileDao.getProfile()

                                    withContext(Dispatchers.Main) {
                                        userProfile = profile
                                        Log.d("PROFILE", "Loaded profile from DB: $profile")
                                    }
                                }
                            }

                            LaunchedEffect(Unit) {

                                healthViewModel.startSimulation(this@MainActivity)
                            }

                            LaunchedEffect(registrationComplete) {

                                Log.d("FL_FLOW", "registrationComplete value = $registrationComplete")

                                if (registrationComplete) {
                                    Log.d("FL_FLOW", "FL sending loop starting")
                                    healthViewModel.startSending(this@MainActivity)
                                }
                            }

                        }
                    }
                }
            }
        }
    }


    // ================= BLE =================

    override fun onResume() {
        super.onResume()

        if (hasPermissions()) {
            startBle()

            LocationUtils.getCurrentLocation { lat, lon ->
                latitudeState.value = lat
                longitudeState.value = lon
                Log.d("LOCATION", "Lat=$lat Lon=$lon")
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun startBle() {

        if (!hasPermissions()) return

        val manager = getSystemService(BLUETOOTH_SERVICE) as BluetoothManager
        bluetoothAdapter = manager.adapter

        if (bluetoothAdapter == null) {
            Log.e("BLE", "Bluetooth not supported")
            return
        }

        if (!bluetoothAdapter.isEnabled) {
            Log.e("BLE", "Bluetooth is OFF")
            return
        }

        val scanner = bluetoothAdapter.bluetoothLeScanner

        if (scanner == null) {
            Log.e("BLE", "BLE Scanner is NULL")
            return
        }

        Log.d("BLE_SCAN", "Starting scan...")

        val scanCallback = object : ScanCallback() {

            override fun onScanResult(
                callbackType: Int,
                result: ScanResult
            ) {
                val device = result.device

                if (device.address == "FB:5D:12:63:14:38") {

                    Log.d("BLE_SCAN", "Device found. Connecting...")

                    scanner.stopScan(this)

                    bluetoothGatt =
                        device.connectGatt(
                            this@MainActivity,
                            false,
                            gattCallback
                        )
                }
            }

            override fun onScanFailed(errorCode: Int) {
                Log.e("BLE_SCAN", "Scan failed: $errorCode")
            }
        }

        scanner.startScan(scanCallback)
    }

    @SuppressLint("MissingPermission")
    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(
            gatt: BluetoothGatt,
            status: Int,
            newState: Int
        ) {

            if (newState == BluetoothProfile.STATE_CONNECTED) {
                Log.d("BLE_CONN", "Connected")
                gatt.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                Log.d("BLE_CONN", "Disconnected")
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {

            Log.d("BLE", "Services discovered")

            val hrService = gatt.getService(hrServiceUuid)
            if (hrService == null) {
                Log.e("BLE", "HR service not found")
                return
            }

            val hrChar = hrService.getCharacteristic(hrCharUuid)
            if (hrChar == null) {
                Log.e("BLE", "HR characteristic not found")
                return
            }

            val notificationEnabled =
                gatt.setCharacteristicNotification(hrChar, true)

            Log.d("BLE", "Notification enabled: $notificationEnabled")

            val descriptor = hrChar.getDescriptor(cccdUuid)

            if (descriptor != null) {
                descriptor.value =
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE

                gatt.writeDescriptor(descriptor)
                Log.d("BLE", "Descriptor written")
            } else {
                Log.e("BLE", "CCCD descriptor not found")
            }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic
        ) {

            if (characteristic.uuid == hrCharUuid) {

                val flag = characteristic.value[0].toInt()

                val format =
                    if (flag and 0x01 != 0)
                        BluetoothGattCharacteristic.FORMAT_UINT16
                    else
                        BluetoothGattCharacteristic.FORMAT_UINT8

                val hr =
                    characteristic.getIntValue(format, 1) ?: 0

                heartRateState.value = hr

                Log.d("BLE_HR", "LIVE HR = $hr")
            }
        }
    }
    // ================= PERMISSIONS =================

    private fun hasPermissions(): Boolean {
        val permissions =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            } else {
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            }

        return permissions.all {
            ContextCompat.checkSelfPermission(this, it) ==
                    PackageManager.PERMISSION_GRANTED
        }
    }

    private fun requestPermissionsIfNeeded() {
        val permissions =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                arrayOf(
                    Manifest.permission.BLUETOOTH_SCAN,
                    Manifest.permission.BLUETOOTH_CONNECT,
                    Manifest.permission.ACCESS_FINE_LOCATION
                )
            } else {
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            }

        val toRequest = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) !=
                    PackageManager.PERMISSION_GRANTED
        }

        if (toRequest.isNotEmpty()) {
            ActivityCompat.requestPermissions(
                this,
                toRequest.toTypedArray(),
                permissionRequestCode
            )
        }
    }
}
