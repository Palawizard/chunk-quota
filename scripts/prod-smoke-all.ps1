[CmdletBinding()]
param(
    [string[]]$OnlyBands,
    [ValidateSet('forge', 'fabric', 'neoforge')]
    [string[]]$OnlyLoaders,
    [switch]$SkipBuild,
    [switch]$Fresh
)

# Runs the production-JAR smoke test for every band and loader in the version matrix.
# Server installs are cached under build/prod-smoke. Passing combinations are recorded
# in results.json with a key made of the hashes of the JAR, the band's gradle.properties
# (loader version), the smoke scripts and the join client, so an interrupted run resumes
# instead of restarting, and any change to one of them is tested again.

. (Join-Path $PSScriptRoot 'common.ps1')
Assert-BandSelection -OnlyBands $OnlyBands -OnlyLoaders $OnlyLoaders

$bandScript = Join-Path $PSScriptRoot 'prod-smoke.ps1'
$resultsPath = Join-Path $ProjectRoot 'build/prod-smoke/results.json'
$modVersion = (Get-ModProperties)['mod_version']

$prior = @{}
if ((Test-Path -LiteralPath $resultsPath) -and -not $Fresh) {
    # Windows PowerShell 5.1 passes a parsed JSON array down the pipeline as one object, so the
    # array is stored first and then enumerated.
    $priorResults = Get-Content -LiteralPath $resultsPath -Raw | ConvertFrom-Json
    foreach ($r in $priorResults) {
        if ($r.Status -eq 'PASS' -and $r.SmokeKey) { $prior["$($r.Band)/$($r.Loader)"] = $r.SmokeKey }
    }
}

$results = New-Object System.Collections.Generic.List[object]
function Add-Result {
    param([string]$Band, [string]$Loader, [string]$Status, [string]$Detail, [string]$SmokeKey)
    $results.Add([pscustomobject]@{ Band = $Band; Loader = $Loader; Status = $Status; Detail = $Detail; SmokeKey = $SmokeKey })
    Write-ResultLine -Status $Status -Text "$Band / $Loader - $Detail"
    New-Item -ItemType Directory -Path (Split-Path -Parent $resultsPath) -Force | Out-Null
    ConvertTo-Json -InputObject $results.ToArray() | Set-Content -LiteralPath $resultsPath -Encoding utf8
}

$smokeInputs = @('prod-smoke.ps1', 'smoke-scenarios.ps1', 'smoke-helpers.ps1', 'common.ps1' | ForEach-Object { Join-Path $PSScriptRoot $_ }) +
    @(Join-Path $ProjectRoot 'testmod/join-bot/JoinBot.java')

function Get-SmokeKey {
    param([object]$LoaderConfig)
    $bandDir = Get-BandDirectory $LoaderConfig
    $jar = Join-Path $bandDir "build/libs/$($LoaderConfig.artifact)-$modVersion.jar"
    if (-not (Test-Path -LiteralPath $jar)) { return $null }
    $files = @($jar, (Join-Path $bandDir 'gradle.properties')) + $smokeInputs
    return (@($files | ForEach-Object { (Get-FileHash -LiteralPath $_ -Algorithm SHA256).Hash }) -join '-')
}

foreach ($band in (Get-VersionMatrix).bands) {
    if ($OnlyBands -and ($band.id -notin $OnlyBands)) { continue }
    foreach ($loaderName in (Get-LoaderNames $band)) {
        if ($OnlyLoaders -and ($loaderName -notin $OnlyLoaders)) { continue }
        $loader = $band.loaders.$loaderName
        $key = "$($band.id)/$loaderName"

        if ($SkipBuild -and -not $Fresh) {
            $smokeKey = Get-SmokeKey $loader
            if ($smokeKey -and $prior[$key] -eq $smokeKey) {
                Add-Result -Band $band.id -Loader $loaderName -Status 'PASS' -Detail 'same JAR and scripts passed in a previous run' -SmokeKey $smokeKey
                continue
            }
        }

        $smokeArgs = @{ BandId = $band.id; Loader = $loaderName }
        if ($SkipBuild) { $smokeArgs.SkipBuild = $true }
        if ($Fresh) { $smokeArgs.Fresh = $true }
        try {
            & $bandScript @smokeArgs
            Add-Result -Band $band.id -Loader $loaderName -Status 'PASS' -Detail 'real dedicated server' -SmokeKey (Get-SmokeKey $loader)
        } catch {
            Add-Result -Band $band.id -Loader $loaderName -Status 'FAIL' -Detail "$($_.Exception.Message)$($_.InvocationInfo.PositionMessage)"
        }
    }
}

Write-Host ''
$results | Select-Object Band, Loader, Status, Detail | Format-Table -AutoSize | Out-String -Width 200 | Write-Host
$failures = @($results | Where-Object Status -eq 'FAIL')
if ($failures.Count -gt 0) { throw "$($failures.Count) production smoke test(s) failed." }
Write-Host 'All production smoke tests passed.' -ForegroundColor Green
