package com.example.data.remote

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.tasks.await

/**
 * Secure online employee account operations.
 *
 * Password verification and credential storage stay on the trusted Functions backend.
 * The Android client receives only a short-lived Firebase custom token and signs in with it.
 */
class EmployeeAccountGateway(
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance("us-central1"),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance()
) {
    data class EmployeeSession(
        val uid: String,
        val username: String,
        val fullName: String,
        val phone: String,
        val ownerUid: String,
        val role: String,
        val isActive: Boolean,
        val permissions: Map<String, Boolean>
    )

    suspend fun createEmployee(
        requestedUid: String,
        username: String,
        fullName: String,
        phone: String,
        password: String,
        permissions: Map<String, Boolean>,
        role: String = "employee",
        isActive: Boolean = true
    ): Map<String, Any?> {
        require(requestedUid.matches(Regex("[a-zA-Z0-9_-]{20,128}"))) {
            "معرّف الموظف غير صالح"
        }
        val payload = mapOf(
            "requestedUid" to requestedUid,
            "username" to username,
            "fullName" to fullName,
            "phone" to phone,
            "password" to password,
            "permissions" to permissions,
            "role" to role,
            "isActive" to isActive
        )
        val result = functions.getHttpsCallable("createEmployeeAccount").call(payload).await()
        @Suppress("UNCHECKED_CAST")
        return result.data as? Map<String, Any?>
            ?: throw IllegalStateException("استجابة إنشاء حساب الموظف غير صالحة")
    }

    suspend fun login(username: String, password: String): EmployeeSession {
        val payload = mapOf("username" to username, "password" to password)
        val result = functions.getHttpsCallable("loginEmployee").call(payload).await()
        @Suppress("UNCHECKED_CAST")
        val response = result.data as? Map<String, Any?>
            ?: throw IllegalStateException("استجابة تسجيل الدخول غير صالحة")
        val token = response["customToken"] as? String
            ?: throw IllegalStateException("لم يستلم التطبيق رمز الدخول الآمن")
        @Suppress("UNCHECKED_CAST")
        val profile = response["profile"] as? Map<String, Any?>
            ?: throw IllegalStateException("بيانات حساب الموظف غير مكتملة")

        auth.signInWithCustomToken(token).await()

        @Suppress("UNCHECKED_CAST")
        val rawPermissions = profile["permissions"] as? Map<String, Any?> ?: emptyMap()
        val permissions = rawPermissions.mapValues { (_, value) -> value == true }
        return EmployeeSession(
            uid = profile["uid"] as? String ?: auth.currentUser?.uid
                ?: throw IllegalStateException("معرّف الموظف غير موجود"),
            username = profile["username"] as? String ?: username,
            fullName = profile["fullName"] as? String ?: "",
            phone = profile["phone"] as? String ?: "",
            ownerUid = profile["ownerUid"] as? String ?: "",
            role = profile["role"] as? String ?: "employee",
            isActive = profile["isActive"] as? Boolean ?: true,
            permissions = permissions
        )
    }

    suspend fun setEmployeeActive(uid: String, active: Boolean) {
        functions.getHttpsCallable("setEmployeeAccountActive")
            .call(mapOf("uid" to uid, "active" to active))
            .await()
    }
}
