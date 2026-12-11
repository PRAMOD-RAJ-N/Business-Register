package com.personal.license

import java.io.File
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.time.LocalDate
import java.util.Base64
import kotlin.system.exitProcess

/**
 * One-time: makes the seller's key pair and writes it to the file given as the first argument
 * (keystore/license-key.properties). Run with: gradlew :licensecore:createLicenseKeys
 */
fun main(args: Array<String>) {
    val file = File(args.firstOrNull() ?: error("Pass the output file"))
    if (file.exists()) {
        System.err.println("$file already exists. Not overwriting: a new key would make every code already sent stop working.")
        exitProcess(1)
    }
    val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    val random = SecureRandom()
    val passphrase = (1..4).joinToString("-") { (1..4).map { Base32.ALPHABET[random.nextInt(32)] }.joinToString("") }
    file.parentFile.mkdirs()
    file.writeText(
        """
        |# Daily Notes licence keys, created ${LocalDate.now()}.
        |# BACK THIS FILE UP together with businessbook-release.jks. NEVER share it or commit it.
        |# If it is lost, no new codes can be made for apps already sold (only a new app version with a new key).
        |#
        |# publicKey           -> built into Daily Notes (it can only CHECK codes)
        |# privateKeyEncrypted -> built into Licence Maker, locked with the passphrase below
        |# passphrase          -> typed once in Licence Maker on your phone
        |publicKey=${Base64.getEncoder().encodeToString(pair.public.encoded)}
        |privateKeyEncrypted=${KeyCrypto.encrypt(pair.private.encoded, passphrase)}
        |passphrase=$passphrase
        |""".trimMargin()
    )
    println("Created $file")
    println("Licence Maker passphrase: $passphrase")
}
