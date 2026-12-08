# Windows AAPT2 resource-container workaround

This host tool does not change application resources, runtime content, manifest requirements, build versions or signing identity. It does not assemble an APK.

In the continuation environment, official Windows AAPT2 from AGP 8.9.2 and installed build-tools 34, 35 and 36 all crashed with exit `0xC0000005` while finalizing ZIP resource output. Even a minimal manifest with no resources reproduced the failure. The emitted files lacked the ZIP central directory and were rejected. Shorter copied inputs and explicit writable native temporary directories did not help.

The official `--output-to-dir` link mode completed successfully. Its DirectoryWriter needs the resource subdirectories created explicitly. The adapter delegates linking to the checksum-pinned official tool in that supported mode, creates the exact directories identified by normal missing-directory diagnostics, then requires a successful compiler exit. It encodes every linked file into a stored ZIP, checks every byte hash and CRC, validates binary resource chunks, and requires the official AAPT2 resource dumper to parse the completed container. Compiler crashes and other failures are propagated. No failed output is promoted.

The ordinary Windows console executable forwards streams to the Python daemon implementation and flushes each forwarded chunk while the input stream remains open. It accepts both `daemon` and AGP's real `m` daemon alias, and both `link` and the native `l` link alias. It preserves AAPT2's actual protocol: `Ready` and `Exiting daemon` on standard output; diagnostics and `Error`/`Done` on standard error. Version, failure propagation, daemon spellings, interactive requests without closing stdin, and all 18 actual Quest resource inputs passed the scratch reproduction. Those inputs generated 20 valid archive entries and the expected package, version 4016, SDK requirements and resource IDs. The adapter executable must be named `aapt2.exe` for AGP's executable-name validation.

Build the disposable host executable with an available Python runtime and the installed .NET C# compiler:

```powershell
python build_aapt_host_adapter.py --aapt2 'C:\path\to\sdk\build-tools\35.0.0\aapt2.exe' --output-directory 'C:\authorized\short\aapt-host'
```

Pass the entire Gradle property as one quoted argument:

```powershell
'-Pandroid.aapt2FromMavenOverride=C:/authorized/short/aapt-host/aapt2.exe'
```

Without that quoting, PowerShell split the property into `-Pandroid` and `.aapt2FromMavenOverride=...`, replacing the project's Android extension lookup with a string. That separate command-line issue did not require a product build-file change.

The executable's adjacent `adapter-config.json` pins the real AAPT2 binary. `aapt-host-events.jsonl` records compiler exit status, all official linked file hashes, independent archive verification, official resource parsing and final output hash. Keep the small source scripts and relevant evidence; omit disposable executable, SDK/cache and scratch directories from source bundles. Split resource outputs are deliberately unsupported by this adapter.
