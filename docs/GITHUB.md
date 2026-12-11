# Publish Relay Music to GitHub

1. Extract the GitHub-ready source archive into a fresh folder. Keep `desktop`, `android`, `docs`, `licenses`, `.github`, `.gitignore`, `README.md` and `THIRD-PARTY-NOTICES.md` together. Do not upload the installed RelayMusic AppData folder.
2. Review third-party licenses, including the modified Cobalt AGPL code. Decide on a compatible license for your own code before making the repository public. No license for original Relay code is asserted by this package. Start private until you have reviewed these terms.
3. Create an empty repository called `relay-music` at https://github.com/new (no initial README, gitignore or license). Install Git for Windows if needed. Open PowerShell in the extracted project root and run:

```powershell
git init -b main
git add .
git status
git commit -m "Initial Relay Music 5.0 source"
git remote add origin https://github.com/YOUR_USERNAME/relay-music.git
git push -u origin main
```

Replace YOUR_USERNAME. Git Credential Manager will handle authentication. If Git asks for your author identity, set your name and your preferred GitHub noreply email first. Check `git status` before committing; do not commit secrets. Alternatively use GitHub Desktop to add this local folder and publish it.

4. In GitHub → Actions → Build Relay Music, choose **Run workflow** if not started by the push. The workflow builds Windows and both Android variants. Open the run, then download artifacts. If the run fails, inspect the first failing build step; it is not a guarantee the build will succeed.
5. For distribution, create a release tagged `v5.0.0` and attach the finished EXE and APKs, not runtime data. Provide corresponding source and notices required by third-party licenses. Windows executables are not Authenticode-signed; Android artifacts from this workflow are debug-signed and may not upgrade an existing local APK. For stable releases, use a securely managed release signing key (never commit it), and review signing and licensing before publishing.
