# Aniyomi adult-stream extensions

Experimental, unofficial source modules for Oppai Stream and HStream.

## Build APKs
1. Open the **Actions** tab.
2. Select **Build extension APKs**.
3. Choose **Run workflow**.
4. Download the `aniyomi-extension-apks` artifact from the completed run.

The workflow builds these modules against the current Keiyoushi extensions-source Gradle project. APKs are not guaranteed until the workflow completes successfully.

## Modules
- Oppai Stream — `src/en/oppaistream`
- HStream — `src/en/hstream`

## Limitations and safety
These are best-effort parsers. Website markup, player hosting, or extension APIs may change and require maintenance. The keyword filter is a heuristic, not age verification, and cannot guarantee that all returned material depicts adults only. Do not use or distribute this extension for material involving minors or ambiguous-age characters. It does not bypass logins, captchas, paywalls, DRM, or other access controls. Respect applicable law, site terms, and copyright.
