# TreeLivesMatter Kotlin backend

This is the Kotlin/JVM REST backend for the TreeLivesMatter Android application. It uses Ktor, PostgreSQL, JDBC connection pooling, BCrypt password hashing, and JWT bearer authentication.

Open this folder as a separate Gradle project in Android Studio. It is a server project and should not be placed inside the Android app's `app/src/main` directory.

## Requirements

- JDK 21
- PostgreSQL
- Internet access on the first Gradle build so Gradle can download its distribution and dependencies

## Database setup

Create a PostgreSQL database named `treelivesmatter`, or use another name and update `JDBC_DATABASE_URL`.

The server applies `src/main/resources/schema.sql` during startup. The schema creates the tables, inserts the sample organizers, tree species, and campaigns, and adds the new admin/payment-reservation columns to an existing database.

When upgrading an existing database, the startup migration reconstructs campaign reservations from pending, unexpired payments. Expired pending payments are then transitioned to `EXPIRED` by the payment-expiry worker.

## Environment variables

Copy `.env.example` as a reference. The server does not automatically load `.env`; set these values in the Android Studio run configuration or in the terminal.

| Variable | Purpose |
|---|---|
| `JDBC_DATABASE_URL` | PostgreSQL JDBC connection URL |
| `DB_USER` | PostgreSQL user |
| `DB_PASSWORD` | PostgreSQL password |
| `JWT_SECRET` | Random secret of at least 32 characters |
| `PORT` | HTTP port, defaults to `8080` |
| `DB_POOL_SIZE` | Maximum database connection pool size |
| `CORS_ALLOWED_HOSTS` | Comma-separated allowed browser-origin hosts |

## Run the server

1. Open the `TreeLivesMatter-Backend` folder in Android Studio.
2. Set the environment variables in the `ApplicationKt` run configuration.
3. Run `ApplicationKt`.
4. Check `http://localhost:8080/api/health`.

The server listens on `0.0.0.0`. For a physical Android phone, use the computer's LAN IP address. For the Android emulator, the host machine is normally reachable at `10.0.2.2`.

## Administrator setup

Public registration never grants administrator privileges. Register the intended admin user normally, then grant the role directly in PostgreSQL:

```sql
UPDATE users
SET is_admin = TRUE
WHERE email = 'admin@example.com';
```

The `/api/profile` response includes `isAdmin`. Administrative routes also check the current database role on every request, so changing a user's role takes effect without relying on a role claim stored in the JWT.

## API endpoints

All endpoints are under `/api`.

| Method | Endpoint | Authentication | Purpose |
|---|---|---|---|
| GET | `/health` | No | Health check |
| POST | `/auth/register` | No | Create an account and return a JWT |
| POST | `/auth/login` | No | Log in and return a JWT |
| GET | `/campaigns` | No | List campaigns currently open for donations |
| GET | `/campaigns/{id}` | No | Get campaign details, organizer, species, and updates |
| GET | `/profile` | Yes | Get the current user's profile |
| PUT | `/profile` | Yes | Update display name, profile image, and consent |
| GET | `/donations` | Yes | List the current user's donations |
| POST | `/donations` | Yes | Create a pending donation and reserve campaign capacity |
| GET | `/donations/{id}` | Yes | Get one of the current user's donations |
| GET | `/payments/{id}` | Yes | Get a payment and its donation |
| GET | `/payments/by-donation/{donationId}` | Yes | Get the payment for a donation |
| GET | `/admin/payments/pending` | Admin | List payments waiting for review |
| POST | `/admin/payments/{id}/approve` | Admin | Approve a verified payment |
| POST | `/admin/payments/{id}/reject` | Admin | Reject a payment and release the reservation |
| GET | `/trees` | Yes | List the current user's funded trees |
| GET | `/trees/{id}/updates` | Yes | List updates for a tree owned by the current user |
| GET | `/leaf-points/balance` | Yes | Get the current Leaf Points balance |
| GET | `/leaf-points/transactions` | Yes | Get the Leaf Points transaction history |
| GET | `/rewards` | No | List active rewards |
| POST | `/rewards/{id}/redeem` | Yes | Redeem a reward using Leaf Points |

For authenticated endpoints, send:

```http
Authorization: Bearer <accessToken>
```

### Create an account

```json
{
  "email": "person@example.com",
  "password": "a-long-password",
  "displayName": "Tree Supporter"
}
```

Registration passwords must contain 9 to 72 UTF-8 bytes because BCrypt has a 72-byte input limit.

### Create a donation

```json
{
  "campaignId": "kalimantan-forest",
  "treeCount": 2,
  "paymentMethod": "QRIS"
}
```

The server calculates the amount, 90% planting share, 10% platform fee, Leaf Points, and estimated CO2 impact. The client must not send its own calculated amount.

### Update a profile

A request that omits `profileImageUri` keeps the current image. To remove the image, send `clearProfileImage: true`.

```json
{
  "displayName": "Tree Supporter",
  "profileImageUri": "https://example.com/profile.png"
}
```

### Admin payment review

A newly created donation remains `PENDING_PAYMENT`, and its payment remains `PENDING`. The app's admin screen retrieves pending items from:

```http
GET /api/admin/payments/pending
```

After independently verifying that the money was actually received, an admin approves it with:

```http
POST /api/admin/payments/{paymentId}/approve
Content-Type: application/json

{
  "note": "Bank transfer verified"
}
```

An admin can reject a payment with:

```http
POST /api/admin/payments/{paymentId}/reject
Content-Type: application/json

{
  "note": "Payment could not be verified"
}
```

Approval runs in one database transaction. It locks the campaign, payment, and donation records, verifies that the payment is still pending, marks the payment and donation as paid, updates campaign funding, credits the donor's Leaf Points and totals, writes the Leaf Points ledger entry, and creates funded-tree records. A repeated approval returns the already-paid result without awarding anything again. A rejection marks the payment and donation as failed and releases the campaign reservation. If money was actually received before the admin rejected the payment, the refund must be handled through the real payment channel.

Pending payments reserve campaign capacity at donation creation. This prevents multiple pending donations from overbooking the same remaining trees. Reservations expire after 30 minutes and a background worker releases expired reservations. Campaign capacity is reserved and updated under a campaign row lock to serialize concurrent donations and reviews.

This project does not connect to a real QRIS, e-wallet, bank, or card payment provider. Admin approval is a manual confirmation workflow; admins must verify the receipt or transaction in the actual payment channel before approving. A production payment integration should use a provider-signed webhook, verify its signature and transaction details, and keep the payment processing operation idempotent.

## Security and deployment

Login attempts are limited per client and email within the running server process. For multiple backend instances, configure rate limiting at a shared API gateway or reverse proxy as well.

Deploy the backend behind an HTTPS reverse proxy or load balancer. Do not expose password or bearer-token traffic over plain public HTTP. Restrict CORS to the exact browser origins that need access and use a strong, randomly generated `JWT_SECRET`.

The backend does not include an admin-creation endpoint. Keep admin-role changes restricted to trusted database operators.

## Android app compatibility

The response models now include `Campaign.reservedTreeCount`, `Payment.reviewedByUserId`, `Payment.reviewedAtEpochMillis`, `Payment.reviewNote`, and `UserProfile.isAdmin`. Update the Android data models to include these properties or configure the Android JSON parser to ignore unknown keys.

Profile updates retain the existing image if `profileImageUri` is omitted. Send `clearProfileImage: true` when the user explicitly removes it.
