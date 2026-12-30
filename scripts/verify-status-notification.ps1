# Run with a connected debug build after changing the persistent notification switch.
$ErrorActionPreference = "Stop"
$state = adb shell run-as com.haoren.focusmode cat no_backup/scenario-last-good.json | ConvertFrom-Json
if ($state.showStatusNotification -isnot [bool]) { throw "Missing notification preference" }
$keys = adb shell cmd notification list
if ($LASTEXITCODE -ne 0) { throw "Cannot query active notifications" }
$visible = [bool]($keys | Select-String '\|com\.haoren\.focusmode\|1101\|')
if ($visible -ne $state.showStatusNotification) { throw "Notification visibility does not match settings. Check notification permission." }
Write-Output "Persistent notification visible=$visible"
