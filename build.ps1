# Builds GsiBoot.apk with the Android SDK command-line tools (no Gradle).
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot
$sdk  = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "$env:LOCALAPPDATA\Android\Sdk" }
$bt   = Get-ChildItem "$sdk\build-tools" | Sort-Object Name -Descending | Select-Object -First 1
if ([int]($bt.Name.Split('.')[0]) -lt 35) { throw "Build Tools 35 or newer is required (found $($bt.Name))." }
$jar  = Get-ChildItem "$sdk\platforms" | Sort-Object Name -Descending | Select-Object -First 1
$android = "$($jar.FullName)\android.jar"
$out  = "$root\build"
Remove-Item $out -Recurse -Force -ErrorAction SilentlyContinue
New-Item -ItemType Directory "$out\classes", "$out\dex" | Out-Null

& "$($bt.FullName)\aapt2.exe" compile --dir "$root\res" -o "$out\res.zip"
if ($LASTEXITCODE) { throw "aapt2 compile failed" }

# Native helpers (rebuilt when the NDK is present).
$ndk = Get-ChildItem "$sdk\ndk" -ErrorAction SilentlyContinue | Sort-Object Name -Descending | Select-Object -First 1
if ($ndk) {
    $cc = "$($ndk.FullName)\toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android29-clang.cmd"
    foreach ($tool in 'zygote_exec', 'apexinfo', 'renamesoname', 'wdfeed', 'resetprop', 'gsigesture') {
        & $cc -static -O2 -o "$root\assets\$tool" "$root\native\$tool.c"
        if ($LASTEXITCODE) { throw "$tool build failed" }
    }

    # binder_ndk shim: soname libbinder_ndk.so, needs the renamed original libbinder_ndr.so.
    # The stub only exists so the linker records that DT_NEEDED entry.
    $stubDir = "$out\stub"
    New-Item -ItemType Directory $stubDir | Out-Null
    Set-Content "$stubDir\stub.c" 'void gsiboot_stub(void) {}'
    $stubArgs = @('-shared', '-fPIC', '-nostdlib', '-o', "$stubDir\libbinder_ndr.so", "$stubDir\stub.c",
        '-Wl,-soname,libbinder_ndr.so')
    & $cc @stubArgs
    if ($LASTEXITCODE) { throw "binder stub build failed" }
    $shimArgs = @('-shared', '-fPIC', '-O2', '-o', "$root\assets\libbinder_ndk_shim.so",
        "$root\native\binder_shim.c", '-Wl,-soname,libbinder_ndk.so', '-Wl,--hash-style=both',
        '-Wl,-z,max-page-size=16384', "-L$stubDir", '-Wl,--no-as-needed', '-lbinder_ndr', '-ldl')
    & $cc @shimArgs
    if ($LASTEXITCODE) { throw "binder shim build failed" }

    # LD_PRELOAD bridge for binder symbols that changed spelling between Android 15 and 17.
    & $cc -shared -fPIC -O2 -o "$root\assets\libgsiboot_compat.so" "$root\native\compat_preload.c" -ldl -llog
    if ($LASTEXITCODE) { throw "compat preload build failed" }

    # Dynamic (not static): it must go through the guest's own linker namespaces.
    & $cc -O2 -o "$root\assets\sphalprobe" "$root\native\sphalprobe.c" -ldl
    if ($LASTEXITCODE) { throw "sphalprobe build failed" }

    # Stand-in apexservice for the guest; dynamic for the same reason as sphalprobe.
    & $cc -O2 -o "$root\assets\apexfake" "$root\native\apexfake.c" -ldl -lbinder_ndk
    if ($LASTEXITCODE) { throw "apexfake build failed" }

    # Holds the host's vold binder across a session and re-registers it on return.
    & $cc -O2 -o "$root\assets\svckeep" "$root\native\svckeep.c" -ldl -lbinder_ndk
    if ($LASTEXITCODE) { throw "svckeep build failed" }

    # Clears the host's no-network flag for the guest's app uids (overlay net_perm).
    & $cc -O2 -o "$root\assets\netperm" "$root\native\netperm.c"
    if ($LASTEXITCODE) { throw "netperm build failed" }

    # Pins a stand-in BPF map the guest's connectivity module expects but the host lacks.
    & $cc -O2 -o "$root\assets\bpfpin" "$root\native\bpfpin.c"
    if ($LASTEXITCODE) { throw "bpfpin build failed" }

    # LSPrivilege temp-root backend (vendored, Apache-2.0) plus the app-only root daemon.
    $cxx = "$($ndk.FullName)\toolchains\llvm\prebuilt\windows-x86_64\bin\aarch64-linux-android29-clang++.cmd"
    if ((Test-Path $cxx) -and (Test-Path "$root\third_party\lsprivilege\src\SOURCES")) {
        Write-Host "Building LSPrivilege temp-root backend..."
        New-Item -ItemType Directory "$out\lib\arm64-v8a" -Force | Out-Null
        $lsp = "$root\third_party\lsprivilege\src"
        $lspSrcs = @(Get-Content "$lsp\SOURCES" | Where-Object { $_.Trim() -ne '' })
        $lspArgs = @('-O2', '-std=c++23', '-fno-rtti', '-Icore', '-DTARGET_CONFIG_H=<kernel/target.h>',
            '-fPIE', '-pie', '-pthread', '-static-libstdc++') + $lspSrcs + @('-o', "$out\lib\arm64-v8a\liblsprivilege.so")
        Push-Location $lsp
        & $cxx @lspArgs
        $lspCode = $LASTEXITCODE
        Pop-Location
        if ($lspCode) { throw "LSPrivilege build failed" }
        & $cc -O2 -pthread -o "$out\lib\arm64-v8a\librootd.so" "$root\native\rootd.c"
        if ($LASTEXITCODE) { throw "rootd build failed" }
    } else {
        Write-Warning "LSPrivilege compiler not found; the temp-root backend will be missing."
    }
}

& "$($bt.FullName)\aapt2.exe" link -I $android --manifest "$root\AndroidManifest.xml" -R "$out\res.zip" -A "$root\assets" -o "$out\base.apk"
if ($LASTEXITCODE) { throw "aapt2 failed" }

$srcs = Get-ChildItem "$root\src" -Recurse -Filter *.java | ForEach-Object FullName
& javac --release 8 -cp "$android;$root\libs\*" -d "$out\classes" @srcs
if ($LASTEXITCODE) { throw "javac failed" }

$classes = Get-ChildItem "$out\classes" -Recurse -Filter *.class | ForEach-Object FullName
$libs = @(Get-ChildItem "$root\libs\*.jar" | ForEach-Object FullName)
& "$($bt.FullName)\d8.bat" --lib $android --min-api 29 --output "$out\dex" @classes @libs
if ($LASTEXITCODE) { throw "d8 failed" }

$dexes = @(Get-ChildItem "$out\dex\*.dex" | ForEach-Object Name)
Push-Location "$out\dex"; & jar uf "$out\base.apk" @dexes; Pop-Location

# Diagnostic class-loading probe for the guest (bundled as assets/probe.dex in the APK).
New-Item -ItemType Directory "$out\probe", "$out\probedex" | Out-Null
& javac --release 8 -cp $android -d "$out\probe" "$root\probe\ProbeMain.java"
if ($LASTEXITCODE) { throw "probe javac failed" }
$probeClasses = @(Get-ChildItem "$out\probe" -Recurse -Filter *.class | ForEach-Object FullName)
& "$($bt.FullName)\d8.bat" --lib $android --min-api 29 --output "$out\probedex" $probeClasses[0]
if ($LASTEXITCODE) { throw "probe d8 failed" }
Copy-Item "$out\probedex\classes.dex" "$root\assets\probe.dex" -Force
Push-Location $root; & "$($bt.FullName)\aapt2.exe" link -I $android --manifest "$root\AndroidManifest.xml" -R "$out\res.zip" -A "$root\assets" -o "$out\base2.apk"; Pop-Location
if ($LASTEXITCODE) { throw "aapt2 relink failed" }
Push-Location "$out\dex"; & jar uf "$out\base2.apk" @dexes; Pop-Location
Move-Item "$out\base2.apk" "$out\base.apk" -Force

if (Test-Path "$out\lib\arm64-v8a\liblsprivilege.so") {
    Push-Location $out
    & jar uf "$out\base.apk" "lib\arm64-v8a\liblsprivilege.so" "lib\arm64-v8a\librootd.so"
    $jarCode = $LASTEXITCODE
    Pop-Location
    if ($jarCode) { throw "adding native libraries failed" }
} else {
    Write-Warning "Temp-root native libraries are missing from this APK."
}

& "$($bt.FullName)\zipalign.exe" -f -p 4 "$out\base.apk" "$out\aligned.apk"
if ($LASTEXITCODE) { throw "zipalign failed" }

$ks = if ($env:GSIBOOT_KEYSTORE) { $env:GSIBOOT_KEYSTORE } else { "$root\debug.keystore" }
$ksPass = if ($env:GSIBOOT_KEYSTORE_PASS) { $env:GSIBOOT_KEYSTORE_PASS } else { "android" }
$keyAlias = if ($env:GSIBOOT_KEY_ALIAS) { $env:GSIBOOT_KEY_ALIAS } else { "gsiboot" }
if (-not (Test-Path $ks)) {
    # keytool writes progress to stderr, which would trip $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    & keytool -genkeypair -keystore $ks -storetype PKCS12 -storepass $ksPass -alias $keyAlias `
        -keypass $ksPass -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=GsiBoot" 2>&1 | Out-Null
    $ErrorActionPreference = 'Stop'
    if (-not (Test-Path $ks)) { throw "keytool failed" }
}
& "$($bt.FullName)\apksigner.bat" sign --ks $ks --ks-pass "pass:$ksPass" --ks-key-alias $keyAlias `
    --key-pass "pass:$ksPass" --out "$root\GsiBoot.apk" "$out\aligned.apk"
if ($LASTEXITCODE) { throw "apksigner failed" }
$hash = (Get-FileHash "$root\GsiBoot.apk" -Algorithm SHA256).Hash.ToLower()
Set-Content "$root\GsiBoot.apk.sha256" $hash
Write-Host "Built $root\GsiBoot.apk"
Write-Host "SHA-256: $hash"
