# Contributing

Thank you for helping with DevPilot. Nobody pushes to `main` or `develop` directly. Every change is a pull request that
the maintainer reviews and merges.

1. For anything bigger than a small fix, open an issue first, so that we agree on the idea before you write code.
2. Fork the repo and create a branch from `develop`, for example `fix-login-message`.
3. Set up the app with the [quick setup](README.md#quick-setup-for-contributors). Use your own keys, and never commit
   `backend/.env`.
   [How DevPilot works](docs/architecture.md) shows where things are.
4. Make one change per pull request. Add or update a test when you change how the backend behaves.
5. Run the checks. The same ones run on your pull request, together with a search for keys and passwords.

   ```powershell
   cd backend; .\mvnw.cmd test
   ```

   ```powershell
   cd frontend; npm run build
   ```

6. Open the pull request against `develop`, not `main`.

`develop` holds the newest reviewed work. The maintainer moves it to `main`.

Your contribution is published under the [MIT license](LICENSE) of this project.

Please be kind and patient with each other, in issues and in reviews.

## Good first tasks

Say in an issue which one you take, so that two people do not do the same work.

- **Clean up:** remove the parts in `frontend/components/ui` and `frontend/public` that nothing uses. Two of the unused
  files still have lint errors, see `.github/workflows/checks.yml`.
- **Website tests:** there are none yet. `frontend/lib` is a good place to start.
- **Setup on Mac and Linux:** the README only shows PowerShell commands.
- **Accessibility:** use the website with only a keyboard or a screen reader, and fix what does not work.

## If you committed a key by accident

Make a new key and delete the old one at once, even if you removed it from the code. Git keeps every old version, and
people search GitHub for keys. Then tell the maintainer as described in [SECURITY.md](SECURITY.md).

## Security problems

Please do not open a public issue for a security problem. See [SECURITY.md](SECURITY.md).
