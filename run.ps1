# Compile all source files and launch the server (run from PowerShell).
$ErrorActionPreference = "Stop"
Push-Location $PSScriptRoot
try {
    New-Item -ItemType Directory -Force -Path "build/classes" | Out-Null
    $sources = (Get-ChildItem "src/main/java" -Filter "*.java").FullName
    if (Get-Command javac -ErrorAction SilentlyContinue) {
        & javac -encoding UTF-8 -d build/classes @sources
    } else {
        & java com.sun.tools.javac.Main -encoding UTF-8 -d build/classes @sources
    }
    if ($LASTEXITCODE -ne 0) { throw "Java compilation failed." }
    & java -cp build/classes Main @args
    if ($LASTEXITCODE -ne 0) { throw "Server exited with code $LASTEXITCODE." }
} finally {
    Pop-Location
}
