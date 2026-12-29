# Security

Please do not open a public issue for a security problem. Use **Report a vulnerability** on the repo's **Security** tab,
and describe what happens, how to repeat it, and what somebody could do with it.

Only the newest version on `main` gets fixes.

Never put real keys, passwords or somebody's personal data in a report. Test on your own copy with your own account, not
on other people's accounts or chats.

## How keys and data are protected

- Keys are only in `backend/.env` on your own computer, or in the private settings of the host. Git ignores that file.
- Every pull request is searched for keys and passwords, and runs without any keys.
- The browser never gets a key. It talks to the website, and the backend refuses requests that do not come from it.
- GitHub tokens are encrypted in the database, passwords are stored as hashes, and scripts cannot read the login cookie.
- GitHub suggests updates for libraries every week.
