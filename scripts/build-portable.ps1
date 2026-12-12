param(
    [Parameter(Mandatory)][string]$JdkHome,
    [Parameter(Mandatory)][string]$BuildDirectory,
    [Parameter(Mandatory)][string]$MainJar
)

$ErrorActionPreference = 'Stop'
$jpackage = Join-Path $JdkHome 'bin/jpackage.exe'
if (-not (Test-Path -LiteralPath $jpackage -PathType Leaf)) {
    throw "jpackage.exe was not found in the Maven JDK: $JdkHome"
}

$stage = Join-Path ([IO.Path]::GetTempPath()) ('vhdiagram-package-' + [guid]::NewGuid().ToString('N'))
$fx = Join-Path $stage 'fx'
New-Item -ItemType Directory -Path $fx | Out-Null
try {
    Copy-Item -LiteralPath (Join-Path $BuildDirectory $MainJar) -Destination $stage
    $dependencies = (Get-Content -LiteralPath (Join-Path $BuildDirectory 'portable-deps.txt') -Raw).Trim()
    foreach ($jar in ($dependencies -split ';')) {
        $name = [IO.Path]::GetFileName($jar)
        if ($name -match '^javafx-(base|graphics|controls|fxml)-.*-win(?:-aarch64)?\.jar$') {
            Copy-Item -LiteralPath $jar -Destination $fx
        } elseif ($name -notmatch '^javafx-') {
            Copy-Item -LiteralPath $jar -Destination $stage
        }
    }
    if ((Get-ChildItem -LiteralPath $fx -File).Count -ne 4) {
        throw 'Expected four JavaFX runtime JARs for Windows.'
    }

    $destination = Join-Path $BuildDirectory 'portable'
    if (Test-Path -LiteralPath (Join-Path $destination 'VHdiagram')) {
        $destination = Join-Path $destination (Get-Date -Format 'yyyyMMdd-HHmmss-fff')
    }
    New-Item -ItemType Directory -Force -Path $destination | Out-Null

    & $jpackage --type app-image --name VHdiagram --input $stage --dest $destination `
        --main-jar $MainJar --main-class MainApp `
        --java-options '--module-path=$APPDIR/fx' `
        --java-options '--add-modules=javafx.controls,javafx.fxml' `
        --java-options '--enable-native-access=javafx.graphics'
    if ($LASTEXITCODE -ne 0) {
        throw "jpackage failed with exit code $LASTEXITCODE."
    }
    Write-Output (Join-Path $destination 'VHdiagram/VHdiagram.exe')
} finally {
    $resolvedStage = (Resolve-Path -LiteralPath $stage).ProviderPath
    if ($resolvedStage -eq [IO.Path]::GetFullPath($stage)) {
        Remove-Item -LiteralPath $resolvedStage -Recurse -Force
    }
}
