# Monta o APK de teste sem Gradle, com as ferramentas que já estão em TV\android-tools.
# Saída: build\mee3008.apk (assinado com chave de teste)
param([switch]$ComPc)   # -ComPc: versão de desenvolvimento, que envia diagnóstico ao PC. Nunca publicar essa.
$ErrorActionPreference = 'Stop'
$raiz  = $PSScriptRoot
$web   = Join-Path $raiz 'web'
$bt    = 'C:\Pojetos IA\TV\android-tools\build-tools\android-14'
$jar   = 'C:\Pojetos IA\TV\android-tools\platform\android-13\android.jar'
$zipfix = 'C:\Pojetos IA\mee-home\tools-corrigir-zip.py'
$out   = Join-Path $raiz ('build\' + (Get-Date -Format 'yyyyMMdd-HHmmss'))   # pasta nova: nada velho vai no APK
New-Item -ItemType Directory -Force $out, "$out\classes", "$out\dex", "$out\assets" | Out-Null

# o protótipo inteiro vai dentro do APK (funciona sem internet)
Copy-Item "$web\*" "$out\assets" -Recurse -Force
if ($ComPc) { Copy-Item "$raiz\privado\pc.txt" "$out\assets\pc.txt" }

& "$bt\aapt2.exe" compile --dir "$raiz\res" -o "$out\res.zip"
if ($LASTEXITCODE) { throw 'aapt2 compile falhou' }
& "$bt\aapt2.exe" link "$out\res.zip" -o "$out\base.apk" -I $jar --manifest "$raiz\AndroidManifest.xml" `
    -A "$out\assets" --min-sdk-version 24 --target-sdk-version 29 --version-code 17 --version-name 0.4.0
if ($LASTEXITCODE) { throw 'aapt2 falhou' }

$fontes = Get-ChildItem "$raiz\src" -Recurse -Filter *.java | ForEach-Object FullName
& javac -encoding UTF-8 -source 8 -target 8 -Xlint:-options -bootclasspath "$jar;$bt\core-lambda-stubs.jar" -d "$out\classes" $fontes
if ($LASTEXITCODE) { throw 'javac falhou' }
$classes = Get-ChildItem "$out\classes" -Recurse -Filter *.class | ForEach-Object FullName
& java -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --release --min-api 24 --lib $jar --output "$out\dex" $classes
if ($LASTEXITCODE) { throw 'd8 falhou' }

& python -I $zipfix "$out\base.apk" "$out\sem-dex.apk"
if ($LASTEXITCODE) { throw 'ajuste do zip falhou' }
Push-Location "$out\dex"; & jar uf "$out\sem-dex.apk" classes.dex; Pop-Location
& "$bt\zipalign.exe" -f -p 4 "$out\sem-dex.apk" "$out\alinhado.apk"
if ($LASTEXITCODE) { throw 'zipalign falhou' }

$ks = Join-Path $raiz '..\android\chave-teste.jks'
if (-not (Test-Path $ks)) {
    & keytool -genkeypair -keystore $ks -storepass mee-teste -keypass mee-teste -alias mee -keyalg RSA -keysize 2048 -validity 10000 -dname 'CN=mee 3008 teste'
}
& java -jar "$bt\lib\apksigner.jar" sign --ks $ks --ks-pass pass:mee-teste --key-pass pass:mee-teste --out "$out\mee3008.apk" "$out\alinhado.apk"
if ($LASTEXITCODE) { throw 'apksigner falhou' }
& java -jar "$bt\lib\apksigner.jar" verify "$out\mee3008.apk"
if ($LASTEXITCODE) { throw 'assinatura inválida' }
Write-Host "APK: $out\mee3008.apk"
Copy-Item "$out\mee3008.apk" (Join-Path $raiz 'build\mee3008.apk') -Force
