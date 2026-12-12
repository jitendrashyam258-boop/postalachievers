# Postal Achievers – app API (server side)

Files for postalachievers.in that power the native Android app:

- `api/v1.php` – JSON API used by the app (same database and rules as the website)
- `includes/fcm.php` – Firebase push for the app (active once `storage/fcm/service-account.json` is uploaded)
- `deploy_api.php` – installer (copies files, hooks Firebase push into `notify_users()`)

No passwords or keys are stored in this repository.
