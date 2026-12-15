param(
  [string]$Jdk=$env:JAVA_HOME,
  [string]$SdkRoot=$env:ANDROID_HOME,
  [string]$Platform="android-37.2",
  [string]$BuildTools="37.0.0",
  [string]$Sdk,
  [string]$Bt,
  [string]$Key,
  [string]$PasswordFile
)
if(!$Sdk){$Sdk=Join-Path $SdkRoot "platforms\$Platform"}
if(!$Bt){$Bt=Join-Path $SdkRoot "build-tools\$BuildTools"}
if(!$Jdk){throw "Set JAVA_HOME to JDK 21"}
$ErrorActionPreference="Stop"
Set-Location $PSScriptRoot
$env:JAVA_HOME=(Resolve-Path $Jdk).Path
$env:Path="$env:JAVA_HOME\bin;$env:Path"
function Invoke-BuildStep($exe){ & $exe @args; if($LASTEXITCODE){throw "$exe exited $LASTEXITCODE"} }
$classes="build/classes-"+[guid]::NewGuid().ToString("N")
New-Item -ItemType Directory -Force build,$classes | Out-Null
Invoke-BuildStep "$Bt\aapt2.exe" compile --dir res -o build/res.zip
Invoke-BuildStep "$Bt\aapt2.exe" link --java build/generated -I "$Sdk\android.jar" --manifest AndroidManifest.xml -o build/base.apk build/res.zip
$sources=(Get-ChildItem src,build/generated -Recurse -Filter *.java).FullName
Invoke-BuildStep javac -encoding UTF-8 --release 11 -classpath "$Sdk\android.jar" -d $classes @sources
Invoke-BuildStep jar cf build/classes.jar -C $classes .
Invoke-BuildStep java -cp "$Bt\lib\d8.jar" com.android.tools.r8.D8 --release --min-api 35 --lib "$Sdk\android.jar" --output $classes build/classes.jar
Invoke-BuildStep jar uf build/base.apk -C $classes classes.dex
Invoke-BuildStep "$Bt\zipalign.exe" -f 4 build/base.apk build/Listok-unsigned.apk
if(!$Key){Write-Output "Unsigned APK in build/Listok-unsigned.apk"; exit 0}
if(!$PasswordFile){$PasswordFile="$Key.pw"}
if(!(Test-Path -LiteralPath $Key) -or !(Test-Path -LiteralPath $PasswordFile)){throw "Signing files missing"}
Invoke-BuildStep java -jar "$Bt\lib\apksigner.jar" sign --v4-signing-enabled false --ks $Key --ks-pass "file:$PasswordFile" --out Listok.apk build/Listok-unsigned.apk
Invoke-BuildStep java -jar "$Bt\lib\apksigner.jar" verify --verbose Listok.apk
Get-Item Listok.apk | Select-Object Name,Length
