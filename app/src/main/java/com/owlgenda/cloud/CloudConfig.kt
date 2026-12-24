package com.owlgenda.cloud

// All three are meant to be public. The database rules, not these, keep each account private.
// While they are empty the app has no accounts, and hides everything about them.
internal const val CLOUD_URL = "https://ahvgrnoveqdydycfeske.supabase.co"
internal const val PUBLIC_KEY = "sb_publishable_W_xz3Xi5tGnVmXZc79RLQw_ZSZq-4aG"
internal const val GOOGLE_CLIENT_ID = "1072279563883-ehf2rqeb9qbb99gflod0er544l66kvgl.apps.googleusercontent.com"

val hasAccounts = CLOUD_URL.isNotEmpty() && GOOGLE_CLIENT_ID.isNotEmpty()
