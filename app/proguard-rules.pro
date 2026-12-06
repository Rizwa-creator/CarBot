# Credential Manager finds its Google provider by reflection; R8 must not strip it.
-if class androidx.credentials.CredentialManager
-keep class androidx.credentials.playservices.** { *; }
