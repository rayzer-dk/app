# Local compatibility runtime

The supplied 2.0.813 ARM64 APK includes the PHP core and an Android-specific native PHP/JNI runtime. This companion runs the original PHP source using the host's installed PHP CLI, without copying proprietary binaries or downloaded service packs into this repository.

Requirements: Python 3.11+, PHP CLI, an authorized copy of the exact APK, and local approved provider modules. The PHP server runs only on 127.0.0.1. On Android a separately installed local terminal/PHP environment is required; this is not yet a standalone APK.

Prepare: python runtime.py prepare --root ./private-runtime --apk /path/to/original.apk

Probe: python runtime.py probe --root ./private-runtime

The probe executes the original Channel, Item, Pager and XmlTools classes on a synthetic fixture. It does not claim that a real provider works.

The imported original core contains no downloaded third-party provider packs. For an authorized local installation, add only modules you have permission to use in the original service directory, configure them normally, and list explicitly approved read-only methods and parameters in private-runtime/approved-services.json. The file is empty by default. Schema: array of objects with id, title, start, methods (array of strings), parameters (array of allowed query parameter names). Do not publish this private directory or credentials. The router delegates to the original index.php and preserves original checks. It does not expose arbitrary files, updater, proxy, authentication or management endpoints.

Start: python runtime.py serve --root ./private-runtime

Connect GlavTV Next's compatible server to http://127.0.0.1:19090/GlavTV/ on the same device. The host PHP environment needs curl, mbstring, simplexml, dom, sqlite3 and zip. If a separate server is needed, use an independently configured authenticated HTTPS service; do not expose this development server externally.

No provider access is implied by installing this companion. The original module configuration and compatibility with each authorized provider still need validation. 

0.3.4: `invoker-probe` tests the real original Invoker loader/dispatcher and serializer on an independent offline fixture, with page 2 and search assertions. It is not a full index.php or live provider test. `diagnose` checks original core, PHP extensions, module framework and approved local modules without printing account configuration. The extracted core defaults to HTTP image paths instead of filesystem paths. Router serves PNG/JPEG/WebP/GIF files only from explicitly approved module directories. The original framework and normal provider setup must already exist for serve. No new live provider is claimed.

### Readiness preflight

`python preflight.py --root ./private-runtime --require-ready` validates all seven common framework components, core files, local config presence and the explicit service approval policy. It does not read account settings or execute modules. Exit 2 means the installation is incomplete. Even a structural pass does not verify a live catalogue or embedded Android PHP. The base APK deliberately fails the readiness check because downloaded modules are absent; the CI test checks that this condition is correctly rejected. The server launcher refuses incomplete installations. Do not count this as an integrated provider or a production-ready standalone app.

### Full local source archive

The `prepare-full` command imports the exact inspected FULL archive into a new private runtime directory, with explicitly authorized service IDs. It copies common source and only those selected service folders, preserves original checks, and excludes the original account configuration and update packages. `approved-services.json` remains empty until a local approval policy and normal configuration are supplied. The import report distinguishes missing implementations from imported code. It does not claim live catalogue availability or standalone Android execution.
