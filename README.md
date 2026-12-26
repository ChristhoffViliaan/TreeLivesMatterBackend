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
| GET | `/admin/campaigns` | Admin | List all campaigns, including drafts and campaigns under review |
| POST | `/admin/campaigns` | Admin | Create a campaign as `DRAFT` |
| PUT | `/admin/campaigns/{id}` | Admin | Update campaign details without changing funding counters or review status |
| POST | `/admin/campaigns/{id}/submit` | Admin | Submit a draft or rejected campaign for review |
| POST | `/admin/campaigns/{id}/approve` | Admin | Approve a pending campaign and make it active |
| POST | `/admin/campaigns/{id}/reject` | Admin | Reject a pending campaign |
| POST | `/admin/campaigns/{id}/updates` | Admin | Append a campaign progress update |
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

The Android `DonationRepository.createDonation(donation)` method may send the full `Donation` model. The endpoint reads only `campaignId`, `treeCount`, and the optional `paymentMethod`; if `paymentMethod` is omitted, it defaults to `OTHER`. The authenticated account determines the donor. The endpoint returns a `CreateDonationResponse`, so the Android repository should return `response.donation`.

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

## Android repository compatibility

The campaign API uses the Android `Campaign` structure: organizer, tree species, and campaign updates are nested in the campaign response. The `CampaignCategory` enum supports `FOREST`, `COASTAL`, and `URBAN`. The backend keeps `reserved_tree_count` internally for donation capacity control, but it is not serialized in the public `Campaign` response. The public campaign `remainingTreeCount` is based on target minus funded trees, matching the Android model.

Campaign creation and editing accept the full `Campaign` JSON model. Creation always starts as `DRAFT`; client-supplied funding counts, reservation counts, and review timestamps are ignored. Updating a campaign preserves its existing status and funding counters. Use the separate submit, approve, and reject routes for status transitions. Campaign updates are appended through the dedicated updates route and are not deleted when the main campaign details are edited.

| Android repository function | Backend request | Response handling |
|---|---|---|
| `CampaignRepository.getActiveCampaigns()` | `GET /api/campaigns` | `List<Campaign>` |
| `CampaignRepository.getCampaignById(id)` | `GET /api/campaigns/{id}` | `Campaign` |
| `CampaignRepository.createCampaign(campaign)` | `POST /api/admin/campaigns` | `Campaign` |
| `CampaignRepository.updateCampaign(campaign)` | `PUT /api/admin/campaigns/{id}` | `Campaign` |
| `DonationRepository.createDonation(donation)` | `POST /api/donations` | Unwrap `CreateDonationResponse.donation` |
| `DonationRepository.getDonationById(id)` | `GET /api/donations/{id}` | `Donation` |
| `DonationRepository.getDonationsForUser(userId)` | `GET /api/donations` | `List<Donation>` for the token owner |
| `LeafPointRepository.getTransactionsForUser(userId)` | `GET /api/leaf-points/transactions` | `List<LeafPointTransaction>` for the token owner |
| `LeafPointRepository.getBalanceForUser(userId)` | `GET /api/leaf-points/balance` | Unwrap `LeafPointBalanceResponse.balance` |
| `LeafPointRepository.getAvailableRewards()` | `GET /api/rewards` | `List<LeafReward>` |
| `LeafPointRepository.redeemReward(userId, rewardId)` | `POST /api/rewards/{id}/redeem` | Unwrap `RedeemRewardResponse.transaction` |
| `PaymentRepository.getPaymentById(id)` | `GET /api/payments/{id}` | Unwrap `PaymentWithDonation.payment` |
| `PaymentRepository.getPaymentForDonation(id)` | `GET /api/payments/by-donation/{id}` | Unwrap `PaymentWithDonation.payment` |
| `TreeRepository.getTreesForUser(userId)` | `GET /api/trees` | `List<FundedTree>` for the token owner |
| `TreeRepository.getTreeUpdates(treeId)` | `GET /api/trees/{id}/updates` | `List<TreeUpdate>` if owned by the token owner |
| `UserRepository.getProfile(userId)` | `GET /api/profile` | `UserProfile` for the token owner |
| `UserRepository.saveProfile(profile)` | `PUT /api/profile` | `UserProfile` |

The user-ID parameters in the Android interfaces are not used to select another account on the server. Authenticated endpoints always derive the account from the JWT, preventing a client from reading or changing another user's data. The Android repository can keep the existing method signatures, but should use the current access token and call the current-user endpoint without relying on the passed `userId`.

Payment creation occurs as part of `POST /api/donations`; there is deliberately no general-purpose client `savePayment` endpoint. The client must not be able to mark a payment as paid or write arbitrary payment state. Keep `PaymentRepository.savePayment(payment)` as a local-cache operation, or remove it from the remote repository interface. Only the admin review endpoints can approve or reject a payment. For payment reads, unwrap the `payment` field from `PaymentWithDonation`.

The `CampaignRepository.createCampaign` and `updateCampaign` methods require an administrator JWT. Profile updates retain the existing image if `profileImageUri` is omitted. Send `clearProfileImage: true` when the user explicitly removes it. The profile update endpoint only uses `displayName`, `profileImageUri`, `clearProfileImage`, and `consent`; it ignores other read-only `UserProfile` properties such as Leaf Points and admin status.
