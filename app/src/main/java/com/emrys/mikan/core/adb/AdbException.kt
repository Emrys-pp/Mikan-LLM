package com.emrys.mikan.core.adb

open class AdbException(message: String) : Exception(message)

class AdbInvalidPairingCodeException : AdbException("Invalid pairing code")
