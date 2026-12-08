param([string]$Adb="adb", [string]$Output="SPUDZWARE-QUEST-4027-LIVE.txt")
# Run BEFORE PLAY. Ctrl+C after the failure/return. Does not clear or erase data.
& $Adb logcat -b main -b system -b events -b crash -v threadtime "SPUDZWARE-LIFECYCLE:I" "SPUDZWARE-JAVA-OUT:I" "SPUDZWARE-JAVA-ERR:I" "SPUDZWARE-JAVA-EXIT:I" "SPUDZWARE-JAVA-CAPTURE:I" "SPUDZWARE-JVM:I" "AndroidRuntime:E" "ActivityTaskManager:I" "ActivityManager:I" "am_kill:I" "wm_destroy_activity:I" "*:S" 2>&1 | Out-File -FilePath $Output -Encoding utf8
