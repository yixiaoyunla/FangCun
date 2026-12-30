param([switch]$CheckAppVault)
$ErrorActionPreference = "Stop"
$res = Join-Path $PSScriptRoot "../app/src/main/res"
$providers = adb shell dumpsys appwidget | Out-String
$widgets = @{
    FocusWidget = @("focus_widget", "4x2")
    FocusWidgetSquare = @("focus_widget_square", "2x2")
    FocusWidgetSlim = @("focus_widget_slim", "4x1")
    FocusWidgetTall = @("focus_widget_tall", "2x4")
}
foreach ($name in $widgets.Keys) {
    $layout, $size = $widgets[$name]
    $spec = ([xml](Get-Content -Raw "$res/xml/$layout.xml")).DocumentElement
    if ("$($spec.targetCellWidth)x$($spec.targetCellHeight)" -ne $size -or
        $spec.initialLayout -ne "@layout/$layout" -or $spec.updatePeriodMillis -ne "0") {
        throw "Invalid widget metadata for $name"
    }
    $xml = [xml](Get-Content -Raw "$res/layout/$layout.xml")
    $ids = $xml.SelectNodes("//TextView") | ForEach-Object { $_.id }
    foreach ($index in 0..3) {
        if ("@+id/mode_$index" -notin $ids) { throw "Missing button $index in $layout" }
    }
    if ($providers -notmatch "com\.haoren\.focusmode\.$name\}[^\n]*\n[^\n]*updatePeriodMillis=0 [^\n]*zombie=false") {
        throw "Missing or inactive widget provider $name on the connected phone"
    }
    Write-Output "$name $size OK"
}

if ($CheckAppVault) {
    if ($providers -notmatch 'pkg:com\.miui\.personalassistant\}\s+provider=[^\n]*com\.haoren\.focusmode/[^\n]*FocusWidget[^\n]*\s+host\.callbacks=[^\n]+\s+views=android\.widget\.RemoteViews') {
        throw "No rendered Focus widget in Xiaomi App Vault"
    }
    Write-Output "Xiaomi App Vault binding OK"
}
