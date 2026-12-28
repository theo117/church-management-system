# Church Management Backend (Spring Boot)

## Run

1. `cd backend`
2. `mvn spring-boot:run`

API base URL: `http://localhost:8080/api`

Required variables: `DATABASE_URL` (for example `jdbc:postgresql://localhost:5432/church_management`), `DATABASE_USER`, `DATABASE_PASSWORD` and `JWT_SECRET`. Every setting is listed in [.env.example](.env.example).

The website calls the production API by default. To use a local backend, open the site on `localhost` and run this once in the browser console:

```js
localStorage.setItem("cms_api_base_url", "http://localhost:8080/api");
```

Set `JWT_SECRET` in the backend runtime environment to a strong random value of at least 32 UTF-8 bytes. Do not commit the value or use a placeholder. Keep it stable across restarts. Rotating it invalidates all existing JWTs, so users must log in again.

## Accounts

- **First administrator:** set `ADMIN_EMAIL` and `ADMIN_PASSWORD` before the first start. The old built-in password `ChangeMe123!` is no longer accepted for any account. If the administrator still has it, set `ADMIN_PASSWORD` and restart once.
- **New accounts:** a person enters a name and email, chooses a password through an emailed link, and then waits for approval. Administrators approve accounts under Settings > New Accounts.
- **Private information:** donations, fund totals, the "Monthly Giving" figure, care alerts and reports are only available to staff (administrator, pastor, secretary, treasurer), not to members. Members also see no email address in the directory except their own.
- **Members added by staff** are already approved. They choose a password with "Create account" or "Forgot password?", or use Google.

### Google sign-in

1. In the [Google Cloud console](https://console.cloud.google.com/apis/credentials), create an OAuth client ID of type "Web application".
2. Under "Authorized JavaScript origins", add each address the site is opened from, such as `https://church.teodordev.co.za`. For local work add both `http://localhost` and `http://localhost:8000`.
3. Set `GOOGLE_CLIENT_ID` and restart the API. No client secret is needed.

### Email

Set `SMTP_HOST`, `SMTP_PORT`, `SMTP_USER`, `SMTP_PASSWORD` and `MAIL_FROM`, and set `APP_FRONTEND_URL` to the address of the website. Until email is configured, the login page hides "Create account" and "Forgot password?". For local work, `MAIL_LOG_ONLY=true` prints emails, including their links, to the console.

## Test

```sh
mvn test
```
