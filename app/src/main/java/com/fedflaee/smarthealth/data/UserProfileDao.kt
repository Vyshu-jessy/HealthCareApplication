package com.fedflaee.smarthealth.data

import androidx.room.*

@Dao
interface UserProfileDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: UserProfileEntity)

    @Query("SELECT * FROM user_profile LIMIT 1")
    suspend fun getProfile(): UserProfileEntity?

    @Update
    suspend fun updateProfile(profile: UserProfileEntity)
}