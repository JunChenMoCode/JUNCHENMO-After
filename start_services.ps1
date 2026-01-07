Write-Host "Starting JCM Services..."

# Check if Nacos is running
$nacosPort = 8148
$nacosRunning = Get-NetTCPConnection -LocalPort $nacosPort -ErrorAction SilentlyContinue

if (-not $nacosRunning) {
    Write-Host "Nacos is NOT running on port $nacosPort. Starting local Nacos..."
    $nacosDir = "$PSScriptRoot\nacos-server\bin"
    if (Test-Path "$nacosDir\startup.cmd") {
        Start-Process -FilePath "$nacosDir\startup.cmd" -ArgumentList "-m standalone" -WorkingDirectory "$nacosDir"
        Write-Host "Waiting for Nacos to start (this may take a few seconds)..."
        Start-Sleep -Seconds 15
    } else {
        Write-Warning "Local Nacos not found at $nacosDir. Please start Nacos manually."
    }
} else {
    Write-Host "Nacos is running."
}

# Function to start a service
function Start-Service-Jar {
    param (
        [string]$JarPath,
        [string]$ServiceName
    )
    if (Test-Path $JarPath) {
        Write-Host "Starting $ServiceName..."
        Start-Process java -ArgumentList "-jar", "$JarPath" -WorkingDirectory "$PSScriptRoot"
    } else {
        Write-Error "Could not find $JarPath"
    }
}

# Infrastructure/Base Services
Start-Service-Jar -JarPath "jcm-gateway/target/jcm-gateway-0.0.1-SNAPSHOT.jar" -ServiceName "Gateway"
Start-Sleep -Seconds 5

# Core Services
Start-Service-Jar -JarPath "jcm-modules/jcm-auth/target/jcm-auth.jar" -ServiceName "Auth Service"
Start-Sleep -Seconds 3
Start-Service-Jar -JarPath "jcm-modules/jcm-system/target/jcm-system.jar" -ServiceName "System Service"
Start-Sleep -Seconds 3

# Extra Services
Start-Service-Jar -JarPath "jcm-modules/jcm-gen/target/jcm-gen-0.0.1-SNAPSHOT.jar" -ServiceName "Gen Service"
Start-Service-Jar -JarPath "jcm-modules/jcm-job/target/jcm-job-0.0.1-SNAPSHOT.jar" -ServiceName "Job Service"
Start-Service-Jar -JarPath "jcm-modules/jcm-doc/target/jcm-doc-0.0.1-SNAPSHOT.jar" -ServiceName "Doc Service"
Start-Service-Jar -JarPath "jcm-modules/jcm-monitor/target/jcm-monitor-0.0.1-SNAPSHOT.jar" -ServiceName "Monitor Service"

Write-Host "All services launch commands issued."
