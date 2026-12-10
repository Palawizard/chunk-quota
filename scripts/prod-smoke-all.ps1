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
# in results.json with a key made of the hashes of the JAR, the test mod JAR, the band's
# gradle.properties (loader version), the root gradle.properties, the version matrix, the
# smoke scripts and the join client, so an interrupted run resumes instead of restarting,
# and any change to one of them is tested again.

. (Join-Path $PSScriptRoot 'common.ps1')
Assert-BandSelection -OnlyBands $OnlyBands -OnlyLoaders $OnlyLoaders

$bandScript = Join-Path $PSScriptRoot 'prod-smoke.ps1'
$resultsPath = Join-Path $ProjectRoot 'build/prod-smoke/results.json'
$modVersion = (Get-ModProperties)['mod_version']

$prior = @{}
if ((Test-Path -LiteralPath $resultsPath) -and -not $Fresh) { $prior = Read-PassedSmokeKeys $resultsPath }

$results = New-Object System.Collections.Generic.List[object]
function Add-Result {
    param([string]$Band, [string]$Loader, [string]$Status, [string]$Detail, [string]$SmokeKey)
    $results.Add([pscustomobject]@{ Band = $Band; Loader = $Loader; Status = $Status; Detail = $Detail; SmokeKey = $SmokeKey })
    Write-ResultLine -Status $Status -Text "$Band / $Loader - $Detail"
    New-Item -ItemType Directory -Path (Split-Path -Parent $resultsPath) -Force | Out-Null
    ConvertTo-Json -InputObject $results.ToArray() | Set-Content -LiteralPath $resultsPath -Encoding utf8
}

$smokeInputs = @('prod-smoke.ps1', 'smoke-scenarios.ps1', 'smoke-quota.ps1', 'smoke-actions.ps1', 'smoke-removals.ps1', 'smoke-markers.ps1', 'smoke-helpers.ps1', 'common.ps1' | ForEach-Object { Join-Path $PSScriptRoot $_ }) +
    @(Get-ChildItem -LiteralPath (Join-Path $ProjectRoot 'testmod/join-bot') -Filter '*.java' -File | Sort-Object Name | ForEach-Object { $_.FullName }) +
    @('gradle.properties', 'versions/version-matrix.json' | ForEach-Object { Join-Path $ProjectRoot $_ })

function Get-InputHash {
    # Taken before the run: a file edited while the server runs must not count as tested.
    param([object]$LoaderConfig)
    $files = @(Join-Path (Get-BandDirectory $LoaderConfig) 'gradle.properties') + $smokeInputs
    return (@($files | ForEach-Object { (Get-FileHash -LiteralPath $_ -Algorithm SHA256).Hash }) -join '-')
}

function Get-SmokeKey {
    param([string]$Jar, [string]$TestModJar, [string]$InputHash)
    if (-not (Test-Path -LiteralPath $Jar) -or -not (Test-Path -LiteralPath $TestModJar)) { return $null }
    $jarHashes = @($Jar, $TestModJar | ForEach-Object { (Get-FileHash -LiteralPath $_ -Algorithm SHA256).Hash }) -join '-'
    return "$jarHashes-$InputHash"
}

foreach ($band in (Get-VersionMatrix).bands) {
    if ($OnlyBands -and ($band.id -notin $OnlyBands)) { continue }
    foreach ($loaderName in (Get-LoaderNames $band)) {
        if ($OnlyLoaders -and ($loaderName -notin $OnlyLoaders)) { continue }
        $loader = $band.loaders.$loaderName
        $key = "$($band.id)/$loaderName"

        $inputHash = Get-InputHash $loader
        $jarName = "$($loader.artifact)-$modVersion.jar"
        $testModName = "cqtest-$($band.compileTarget)-$loaderName.jar"
        # A PASS is recorded for the copies the server loaded, not for the build folders, which a
        # build can replace while the smoke test runs.
        $testedMods = Join-Path $ProjectRoot "build/prod-smoke/$($band.id)-$loaderName/mods"
        $bandDir = Get-BandDirectory $loader
        if ($SkipBuild -and -not $Fresh) {
            $smokeKey = Get-SmokeKey (Join-Path $bandDir "build/libs/$jarName") (Join-Path $bandDir "build/testmod/$testModName") $inputHash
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
            Add-Result -Band $band.id -Loader $loaderName -Status 'PASS' -Detail 'real dedicated server' -SmokeKey (Get-SmokeKey (Join-Path $testedMods $jarName) (Join-Path $testedMods $testModName) $inputHash)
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
