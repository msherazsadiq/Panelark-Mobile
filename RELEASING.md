# Releasing the library

People add the library with one line, once it is on [Maven Central](https://central.sonatype.com):

```kotlin
implementation("com.panelark:panelark-compose:0.1.0")
```

Everything in this repository is ready for it. The first release needs an account, a domain and a signing key.

## Once, before the first release

### 1. Prove that the name is yours

The library is published as `com.panelark`, so you need the domain **panelark.com**.

1. Sign in at [central.sonatype.com](https://central.sonatype.com).
2. Click your name, then **View Namespaces**, then add `com.panelark`.
3. Copy the **Verification Key**.
4. Where your domain's DNS is managed, add a **TXT** record on `panelark.com` itself, with the key as its value.
5. When the record is visible (`dig TXT panelark.com`), choose **Verify Namespace** and **Confirm**. Wait for **Verified**.

### 2. Make a token

1. Open [central.sonatype.com/usertoken](https://central.sonatype.com/usertoken) and choose **Generate User Token**.
2. Keep the username and password it shows. They are shown once, and they are not your sign-in.

### 3. Make a signing key

Install GnuPG first. On a Mac: `brew install gnupg`.

```bash
gpg --full-generate-key                                      # your name, your email, a password
gpg --list-keys --keyid-format short                         # shows the key ID
gpg --keyserver keyserver.ubuntu.com --send-keys YOUR_KEY_ID # so others can check it
gpg --export-secret-keys --armor YOUR_KEY_ID | pbcopy        # copies the private key
```

Keep the private key and its password in a password manager.

### 4. Give them to GitHub

In this repository: **Settings**, **Secrets and variables**, **Actions**, **New repository secret**.

| Name | Value |
| --- | --- |
| `MAVEN_CENTRAL_USERNAME` | The token's username |
| `MAVEN_CENTRAL_PASSWORD` | The token's password |
| `SIGNING_KEY` | The private key you copied, all lines |
| `SIGNING_KEY_PASSWORD` | The key's password |

## Each release

1. Change `version` in `sdk/build.gradle.kts`, for example to `0.2.0`. Commit and push.
2. Wait until **Build** is green.
3. Send a tag with the same number:

   ```bash
   git tag v0.2.0
   git push origin v0.2.0
   ```

4. **Release** starts by itself. It tests, builds, signs and uploads.
5. Open [Deployments](https://central.sonatype.com/publishing/deployments). When it says **Validated**, choose **Publish**.
6. After a while the version can be used. Try it in a new project.

A published version can never be changed or removed. If something is wrong, release a higher number.

## After the first release

- `README.md` here: remove "not on Maven Central yet" and the `mavenLocal()` part.
- In [Panelark](https://github.com/msherazsadiq/Panelark): `install.md`, `overview.md`, `release-notes.md`, `troubleshooting.md` and the Downloads page.
