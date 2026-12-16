package dev.rideguard.app

internal enum class DetectorConnection { CHECKING, DISABLED, UNRESPONSIVE, CONNECTED }

internal enum class SetupStep { CHECK, RESTRICTIONS, ACCESSIBILITY, RETRY, READY }

internal fun setupStep(connection: DetectorConnection, sdk: Int, reviewed: Boolean): SetupStep =
    when (connection) {
        DetectorConnection.CHECKING -> SetupStep.CHECK
        DetectorConnection.CONNECTED -> SetupStep.READY
        DetectorConnection.UNRESPONSIVE -> SetupStep.RETRY
        DetectorConnection.DISABLED -> if (sdk >= 33 && !reviewed) SetupStep.RESTRICTIONS else SetupStep.ACCESSIBILITY
    }
