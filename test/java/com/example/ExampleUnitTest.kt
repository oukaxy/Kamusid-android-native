package com.example

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest

class ExampleUnitTest {
  @Test
  fun addition_isCorrect() {
    val pin = "8045"
    val bytes = ("vault:" + pin).toByteArray()
    val md = MessageDigest.getInstance("SHA-256")
    val digest = md.digest(bytes)
    val hash = digest.fold("") { str, it -> str + "%02x".format(it) }
    println("MY_HASH_RESULT: $hash")
    assertEquals(4, 2 + 2)
  }
}
