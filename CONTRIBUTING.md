# Contributing

Thank you for helping with DevPilot. Nobody pushes to `main` or `develop` directly. Every change is a pull request that
the maintainer reviews and merges.

1. For anything bigger than a small fix, open an issue first, so that we agree on the idea before you write code.
2. Fork the repo and create a branch from `develop`, for example `fix-login-message`.
3. Set up the app as described in the [README](README.md). Use your own keys, and never commit `backend/.env`.
   [How DevPilot works](docs/architecture.md) shows where things are.
4. Make one change per pull request. Add or update a test when you change how the backend behaves.
5. Run the checks. The same ones run on your pull request.

   ```powershell
   cd backend; .\mvnw.cmd test
   ```

   ```powershell
   cd frontend; npm run build
   ```

6. Open the pull request against `develop`, not `main`.

`develop` holds the newest reviewed work. The maintainer moves it to `main`.

Your contribution is published under the [MIT license](LICENSE) of this project.

## Security problems

Please do not open a public issue for a security problem. See [SECURITY.md](SECURITY.md).
