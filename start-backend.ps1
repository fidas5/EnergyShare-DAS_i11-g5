# Run from PowerShell after configuring .env and the local Keycloak realm.
[CmdletBinding()]
param([switch]$SkipBuild)

$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    docker compose config --quiet
    if ($LASTEXITCODE) { throw 'Configuration Docker invalide. Vérifiez .env et .env.example.' }

    if (-not $SkipBuild) {
        # Each Java Dockerfile copies the JAR built by its Maven wrapper.
        foreach ($module in @(
            'Backend/eureka-server/eureka-server',
            'Backend/api-gateway',
            'Backend/microservices/user-household-service',
            'Backend/microservices/energy-monitoring-service',
            'Backend/microservices/energy-marketplace-service',
            'Backend/microservices/energy-transaction-service'
        )) {
            Push-Location $module
            try {
                Write-Host "Compilation de $module"
                & .\mvnw.cmd -B clean package -DskipTests
                if ($LASTEXITCODE) { throw "Compilation impossible pour $module" }
            } finally {
                Pop-Location
            }
        }
        docker compose up -d --build
    } else {
        docker compose up -d --no-build
    }
    if ($LASTEXITCODE) { throw 'Échec du démarrage Docker Compose.' }

    # A running JVM may still be missing from the discovery registry.
    $expected = @('API-GATEWAY', 'USER-HOUSEHOLD-SERVICE', 'ENERGY-MONITORING-SERVICE',
                  'ENERGY-MARKETPLACE-SERVICE', 'TRANSACTION-SERVICE', 'RAG-ASSISTANT-SERVICE')
    $limit = (Get-Date).AddMinutes(5)
    do {
        $available = @()
        try {
            $registry = Invoke-RestMethod 'http://localhost:8761/eureka/apps' -Headers @{Accept='application/json'} -TimeoutSec 5
            $available = @($registry.applications.application | Where-Object { $_.instance.status -contains 'UP' } | ForEach-Object { $_.name })
        } catch {
            Write-Verbose $_
        }
        $missing = @($expected | Where-Object { $_ -notin $available })
        if ($missing.Count -eq 0) { break }
        Write-Host "En attente dans Eureka : $($missing -join ', ')"
        Start-Sleep -Seconds 5
    } while ((Get-Date) -lt $limit)
    if ($missing.Count) { throw "Services absents dans Eureka : $($missing -join ', ')" }
    Invoke-RestMethod 'http://localhost:8180/realms/energyshare/.well-known/openid-configuration' -TimeoutSec 10 | Select-Object issuer
    # The gateway refreshes its own discovery cache after Eureka receives registrations.
    $limit = (Get-Date).AddMinutes(3)
    do {
        try {
            $response = Invoke-WebRequest 'http://127.0.0.1:8090/ready' -UseBasicParsing -TimeoutSec 8 -MaximumRedirection 0
            if ($response.StatusCode -eq 200) { break }
        } catch {
            Write-Verbose $_
        }
        if ((Get-Date) -ge $limit) {
            throw 'Gateway indisponible. Vérifiez docker compose ps et docker compose logs api-gateway.'
        }
        Write-Host 'En attente des cinq services depuis la Gateway...'
        Start-Sleep -Seconds 3
    } while ($true)
    docker compose ps
    Write-Host 'Gateway http://localhost:8090  |  Swagger http://localhost:8090/swagger-ui/index.html'
} finally {
    Pop-Location
}
