# 0.5.0-api102

- Preserve the existing ImportHook implementation from 0.4.0 unchanged.
- Add a separate modern API 102 entry, MixHook, restoring only function 6 (mix) in the native fold-device account menu. Reuse the original preference and click handling; no extra shortcuts or newly built theme UI.
- Remove MainActivity.java and all application activity/launcher declarations. No desktop icon or module settings screen. Manage through LSPosed.
- No version/signature allowlist; method/field names remain a structural profile derived from Theme Manager 80.9.4.0, not universal compatibility.
- Scope only com.android.thememanager. Restart Themes after installing/enabling. Open the theme app's own My/Account page to find 混搭. Import remains on the native local-theme list; the removed module launcher no longer opens that page for you.
- No unlock of other hidden menu entries, theme licensing, component validation, boot-animation eligibility or AOD eligibility.
- CI checks both modern module entries, absence of launcher/activities and MainActivity DEX code, lint and APK signature. Passing CI is not a successful device test.
- Debug signing keys are ephemeral: updating over an older build may fail with a signature conflict. Only uninstall the old standalone module if necessary, never the theme app. Re-enable scope afterwards. Avoid enabling duplicate HyperCeiler import restoration simultaneously.

Historical README instructions mentioning a launcher or a fixed version whitelist describe earlier releases; use this changelog for 0.5.0.
