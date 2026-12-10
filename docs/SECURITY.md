# Security and privacy rules

WristPipe is currently developed in a public GitHub repository. Treat every committed file as publicly readable.

Never commit:

- Android signing keystores (`.jks`, `.keystore`, `.p12`, `.pfx`).
- Keystore passwords, API tokens, access tokens, or credentials.
- `.env` files, local.properties, or machine-specific secrets.
- Personal media, call logs, private device dumps, or identifiable user data.

Release signing material belongs in GitHub Actions Secrets. Workflows must decode secrets only into temporary runner storage, use them only for the signing step, and never print them.

The app should use the Storage Access Framework for user-selected phone files and app-private storage on the watch. Do not request broad storage permissions unless a later, clearly justified feature requires them.

## When to make the repository private

The current public repository is acceptable while it contains only source code, generic documentation, and test scaffolding. Change it to **private before** adding any proprietary assets, private datasets/logs, personal information, credentials, signing configuration, or code you do not want publicly visible. Making it private does not remove copies already cloned or downloaded while it was public.
