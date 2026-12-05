# Overnight 2026-12-05: Family as the main screen

## Choices for David

- Test rig: the debug build trusts a throwaway test CA (debug source set only, through
  `<debug-overrides>`); the alternative was a user-installed CA on the emulator, which needs
  taps in system settings each time the emulator is wiped.

## Slice: test rig

What changed: a throwaway server + Overland bridge on the build box (release
v0.17.0-ibasho.4 binaries, sums checked, fake people Ada, Tomas, Nina in Mountain View), and
one app commit: debug builds trust the rig's CA (`app/src/debug/res/raw/fm1205_rig_ca.pem`,
`app/src/debug/res/xml/network_security_config.xml`). Release builds unchanged.

How verified: the debug build on the emulator read the rig server's version over HTTPS,
registered Ada through the app's own register dialog, and Settings → Family showed Tomas
(posted through the Overland bridge, the iPhone path) and Nina as "Shares with you. Last
place just now" with their batteries. rounds-check passes on the worktree.

Left / noticed for later slices:
- The register dialog's Registration token field sits on a second page of the dialog with no
  page arrows; only a long slow swipe reaches it, and Enter from the password goes to Cancel.
  Someone joining a token-protected family server could easily miss it. Worth fixing in the
  easy-join work (one page, or the token folded into a join link).
- Ada is not sharing yet (box unticked), so nobody sees her; later slices can tick it.
