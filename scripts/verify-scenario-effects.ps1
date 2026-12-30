param(
    [int]$Cycles = 2,
    [int]$SettleSeconds = 3
)

$ErrorActionPreference = "Stop"
$uiDump = Join-Path ([IO.Path]::GetTempPath()) "focus-mode-window.xml"

function Get-Ui {
    adb shell rm -f /sdcard/window.xml | Out-Null
    adb shell uiautomator dump /sdcard/window.xml | Out-Null
    adb pull /sdcard/window.xml $uiDump | Out-Null
    return [xml](Get-Content -Raw -LiteralPath $uiDump)
}

function Select-Scenario([string]$label) {
    $ui = Get-Ui
    if ($ui.SelectSingleNode("//node[@selected='true']//node[@text='$label']")) { return }
    $node = $ui.SelectSingleNode(
        "//node[@text='$label']/ancestor::node[@clickable='true'][1]"
    )
    if ($null -eq $node) {
        $selected = $ui.SelectSingleNode(
            "//node[@checkable='true' and @checked='true']//node[@text='$label']"
        )
        if ($null -ne $selected) {
            return
        }
        throw "Scenario card not found or not clickable: $label"
    }

    if ($node.bounds -notmatch '^\[(\d+),(\d+)\]\[(\d+),(\d+)\]$') {
        throw "Unexpected bounds for ${label}: $($node.bounds)"
    }

    $x = [int](([int]$Matches[1] + [int]$Matches[3]) / 2)
    $y = [int](([int]$Matches[2] + [int]$Matches[4]) / 2)
    adb shell input tap $x $y | Out-Null
}

function Get-AppliedNightMode {
    $output = (adb shell dumpsys uimode) -join "`n"
    if ($output -notmatch 'mComputedNightMode=(true|false)') {
        throw "Could not read mComputedNightMode"
    }
    $computedDark = $Matches[1] -eq "true"

    $modeMatches = [regex]::Matches($output, "mCurUiMode=0x([0-9a-fA-F]+)")
    if ($modeMatches.Count -eq 0) {
        throw "Could not read mCurUiMode"
    }
    $uiMode = [Convert]::ToInt32(
        $modeMatches[$modeMatches.Count - 1].Groups[1].Value,
        16
    )
    $configurationDark = ($uiMode -band 0x30) -eq 0x20
    if ($computedDark -ne $configurationDark) {
        throw "UI mode is inconsistent: computed=$computedDark uiMode=$uiMode"
    }
    if ($configurationDark) {
        return "yes"
    }
    return "no"
}

function Get-DndState {
    $output = ((adb shell settings get global zen_mode) -join "").Trim()
    if ($output -notmatch '^\d+$') {
        throw "Could not read DND state: $output"
    }
    return [int]$output
}

adb shell am force-stop com.haoren.focusmode | Out-Null
adb shell monkey -p com.haoren.focusmode -c android.intent.category.LAUNCHER 1 | Out-Null
Start-Sleep -Seconds 3

Select-Scenario "睡眠"
Start-Sleep -Seconds 2

for ($cycle = 1; $cycle -le $Cycles; $cycle++) {
    Select-Scenario "工作"
    Start-Sleep -Seconds $SettleSeconds
    $light = Get-AppliedNightMode
    $workDnd = Get-DndState
    Write-Output "cycle $cycle work light=$light dnd=$workDnd"
    if ($light -ne "no") {
        throw "Work did not apply the system light mode"
    }
    if ($workDnd -ne 0) {
        throw "Work did not turn off system DND"
    }

    Select-Scenario "睡眠"
    Start-Sleep -Seconds $SettleSeconds
    $dark = Get-AppliedNightMode
    $sleepDnd = Get-DndState
    Write-Output "cycle $cycle sleep dark=$dark dnd=$sleepDnd"
    if ($dark -ne "yes") {
        throw "Sleep did not apply the system dark mode"
    }
    if ($sleepDnd -eq 0) {
        throw "Sleep did not turn on system DND"
    }
}

Select-Scenario "恢复按计划运行"
Start-Sleep -Seconds $SettleSeconds
Write-Output "Restored automatic schedule"
