package com.example.bydkzmini.protocol

data class BydSession(
    val userId: String,
    val superId: String,
    val signToken: String,
    val encryToken: String,
    val loginTime: Long = System.currentTimeMillis(),
)
