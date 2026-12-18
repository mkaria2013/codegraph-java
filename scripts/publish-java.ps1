# Publish a Java project graph to the CodeGraph Forge app.
# Usage: .\scripts\publish-java.ps1 -Project <folder> -Product <id> -Source <id> [-UrlFile <file>] [-MaxCommits 300] [-Classpath a.jar;b.jar]
# The secret comes from env CODEGRAPH_UPLOAD_SECRET or a hidden prompt. The URL comes from a local file, not the repo.
param(
  [Parameter(Mandatory = $true)][string]$Project,
  [Parameter(Mandatory = $true)][string]$Product,
  [Parameter(Mandatory = $true)][string]$Source,
  [string]$UrlFile = "$env:TEMP\cg-upload-url.txt",
  [int]$MaxCommits = 300,
  [string]$Classpath = ''
)
$jar = Get-ChildItem (Join-Path $PSScriptRoot '..\target') -Filter 'codegraph-java-*.jar' -ErrorAction SilentlyContinue |
  Where-Object { $_.Name -notlike 'original-*' } | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $jar) { throw "Build first: mvn -q -B package" }
if (-not (Test-Path $Project)) { throw "Project folder not found: $Project" }
if (-not (Test-Path $UrlFile)) { throw "URL file not found: $UrlFile" }
$prompted = $false
if (-not $env:CODEGRAPH_UPLOAD_SECRET) {
  $s = Read-Host 'Paste the upload secret (input is hidden)' -AsSecureString
  $env:CODEGRAPH_UPLOAD_SECRET = [Runtime.InteropServices.Marshal]::PtrToStringBSTR([Runtime.InteropServices.Marshal]::SecureStringToBSTR($s))
  $prompted = $true
}
# The admin page shows the secret inside a full PowerShell line. Accept that full line too, and remove spaces around the value.
$v = $env:CODEGRAPH_UPLOAD_SECRET.Trim()
if ($v -match '^\$env:CODEGRAPH_UPLOAD_SECRET\s*=\s*["'']?([^"'']+)["'']?\s*$') { $v = $Matches[1].Trim() }
$env:CODEGRAPH_UPLOAD_SECRET = $v
$cgArgs = @('-jar', $jar.FullName, $Project, '--publish', '--product', $Product, '--source', $Source, '--url-file', $UrlFile, '--max-commits', $MaxCommits)
if ($Classpath) { $cgArgs += @('--classpath', $Classpath) }
$sw = [Diagnostics.Stopwatch]::StartNew()
& java @cgArgs
if ($LASTEXITCODE -ne 0 -and $prompted) { Remove-Item Env:CODEGRAPH_UPLOAD_SECRET -ErrorAction SilentlyContinue }
$code = $LASTEXITCODE
$sw.Stop()
Write-Host ("Publish finished with exit code {0} in {1:N1} s." -f $code, $sw.Elapsed.TotalSeconds)
exit $code
