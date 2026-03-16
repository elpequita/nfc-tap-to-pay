# 📱 NFC Tap-to-Pay — Accept Credit Card Payments with Your Phone

> Turn any compatible Android phone into a credit card terminal — no extra hardware required.

---

## Table of Contents

1. [What This Is](#what-this-is)
2. [How It Works — The Full Picture](#how-it-works--the-full-picture)
   - [The Technology Stack](#the-technology-stack)
   - [Step-by-Step Payment Flow](#step-by-step-payment-flow)
   - [How the Money Moves (Bank Flow)](#how-the-money-moves-bank-flow)
   - [What Data is Actually Transmitted](#what-data-is-actually-transmitted)
   - [Payment Confirmation Breakdown](#payment-confirmation-breakdown)
3. [What You Need to Set Up](#what-you-need-to-set-up)
   - [Stripe Account Setup](#stripe-account-setup)
   - [Android Requirements](#android-requirements)
   - [Backend Server Setup](#backend-server-setup)
4. [Project Structure](#project-structure)
5. [Running the App](#running-the-app)
6. [Testing](#testing)
7. [Security Model](#security-model)
8. [Fees & Payouts](#fees--payouts)
9. [FAQ](#faq)

---

## What This Is

This project demonstrates how to build a **Tap-to-Pay** Android app that uses your phone's built-in **NFC chip** to read credit/debit cards and digital wallets (Apple Pay, Google Pay, Samsung Pay) — and charge them, for real money.

**No card reader hardware needed. The phone IS the terminal.**

It uses:
- **Stripe Terminal SDK** for Android (handles NFC, encryption, PCI compliance)
- A **Node.js backend** to create PaymentIntents and finalize charges
- **Stripe's payment network** as the bridge to banks

---

## How It Works — The Full Picture

### The Technology Stack

```
Customer's Card / Phone Wallet
         │
         │  NFC Radio (13.56 MHz, ≤4cm range)
         ▼
  Your Android Phone  ◄──── Stripe Terminal SDK (handles all NFC + crypto)
         │
         │  HTTPS (TLS 1.3)
         ▼
  Your Backend Server  ◄──── Creates & confirms PaymentIntents via Stripe API
         │
         │  Stripe's Network (private, encrypted)
         ▼
  Stripe (Payment Processor / Gateway)
         │
         │  Card Network Rails
         ▼
  Card Network (Visa / Mastercard / Amex / Discover)
         │
         │  Authorization Request
         ▼
  Issuing Bank (customer's bank — Chase, Citi, etc.)
         │
         │  Approve / Decline
         ▼
  Back up the chain → Your app gets result in ~1-3 seconds
```

---

### Step-by-Step Payment Flow

Here's exactly what happens when a customer taps their card:

#### Step 0 — App Startup (before any payment)
```
App starts → calls YOUR backend → backend calls Stripe API for a
"Connection Token" → token sent back to app → Stripe Terminal SDK
uses token to authenticate. This proves your app is tied to your
Stripe account.
```

#### Step 1 — Create a Payment Intent (your backend)
```
Customer owes $25.00
→ Your app tells your backend: "charge $2500 cents"
→ Your backend calls Stripe API: POST /v1/payment_intents
  { amount: 2500, currency: "usd", payment_method_types: ["card_present"] }
→ Stripe returns a PaymentIntent with:
  - id: "pi_3ABC..."
  - client_secret: "pi_3ABC_secret_XYZ"
  - status: "requires_payment_method"
```

#### Step 2 — Collect the Payment (phone reads the card)
```
SDK calls: terminal.collectPaymentMethod(paymentIntent)
→ Stripe SDK activates NFC chip on your phone
→ Phone displays "Tap Card" screen
→ Customer taps card (or Apple Pay / Google Pay)

What happens during the tap (milliseconds):
  1. Phone sends NFC "SELECT" command to card
  2. Card responds with its AID (Application ID — identifies Visa/MC/etc.)
  3. Phone and card perform EMV cryptographic handshake
  4. Card generates a unique, one-time cryptogram (not the card number!)
  5. Stripe SDK encrypts all of this with Stripe's public key
  6. You NEVER see the card number — it never leaves the Stripe SDK

Result: SDK returns a PaymentMethod object with encrypted card data
```

#### Step 3 — Process the Payment (your backend confirms)
```
App sends PaymentIntent ID to your backend
→ Backend calls Stripe API: POST /v1/payment_intents/{id}/confirm
→ Stripe decrypts the card data, forwards to card network
→ Card network contacts issuing bank
→ Bank checks: sufficient funds? fraud signals? matches billing zip?
→ Bank responds: APPROVED or DECLINED (with reason code)
→ Stripe returns result to your backend
→ Backend returns result to your app
→ App shows ✅ or ❌ to cashier
```

#### Step 4 — Settlement (money actually moves)
```
Authorization ≠ Money in your account.

Day 0 (tap happens): Authorization placed — funds "held" on customer's card
Day 1-2 (automatic batch): Stripe submits captured transactions to card networks
Day 2-7: Card network settles with Stripe; Stripe settles with YOUR bank
Default payout schedule: 2 business days after payment

You can configure: daily, weekly, or manual payouts in Stripe Dashboard.
```

---

### How the Money Moves (Bank Flow)

```
Customer's Bank (Issuing Bank)
  → Holds $25.00 from customer's available balance
  → Sends authorization code back through Visa/MC network

Card Network (Visa / Mastercard / Amex)
  → Routes authorization request/response
  → Takes interchange fee (~1.5-2.5% of transaction, goes to issuing bank)

Stripe (Acquiring Processor)
  → Receives authorization
  → Batches daily captures
  → Pays out to your bank account
  → Charges you: 2.7% + $0.05 per tap (Terminal rate, US)

Your Bank Account
  → Receives net amount: $25.00 - Stripe fee = ~$24.27
  → Typically 2 business days after transaction
```

**Key distinction:**
- **Authorization**: Approved or declined in ~1-3 seconds ✅
- **Capture**: Funds actually charged to the card (happens automatically or manually)
- **Settlement**: Money hits your account (2-7 business days)

---

### What Data is Actually Transmitted Over NFC

This is important — **the card number is NEVER sent in plain text.**

What actually goes over the NFC radio:

| Data | What it is | Readable by you? |
|------|-----------|-----------------|
| AID (Application ID) | Identifies Visa/MC/Amex app on the card | ✅ Yes |
| PAN (Card Number) | 16-digit card number | ❌ Encrypted |
| Expiry Date | Card expiry | ❌ Encrypted |
| Cryptogram | One-time-use code proving this tap is real | ❌ Encrypted |
| Transaction Counter | Increments each tap | ✅ Yes |
| Amount | Dollar amount being charged | ✅ Yes |

The **EMV cryptogram** is the key security feature: even if someone intercepts the NFC signal, they can't replay it — the cryptogram is only valid for this one transaction.

---

### Payment Confirmation Breakdown

After a payment completes, the PaymentIntent has a `status` field and a `charges` object:

```json
{
  "id": "pi_3Abc123",
  "status": "succeeded",
  "amount": 2500,
  "currency": "usd",
  "charges": {
    "data": [{
      "id": "ch_3Abc456",
      "paid": true,
      "amount": 2500,
      "receipt_url": "https://pay.stripe.com/receipts/...",
      "payment_method_details": {
        "card_present": {
          "brand": "visa",
          "last4": "4242",
          "exp_month": 12,
          "exp_year": 2028,
          "fingerprint": "unique_card_fingerprint",
          "funding": "credit",
          "receipt": {
            "account_type": "credit",
            "application_name": "Visa Credit",
            "authorization_code": "123456",
            "authorization_response_code": "00",
            "cardholder_verification_method": "none",
            "dedicated_file_name": "A0000000031010",
            "terminal_verification_results": "0000000000",
            "transaction_status_information": "0000"
          }
        }
      }
    }]
  }
}
```

**Key fields explained:**
- `authorization_code`: The bank's approval code (keep this for records)
- `authorization_response_code`: `"00"` = approved, other codes = declined reasons
- `cardholder_verification_method`: `none` (under limit), `pin` (over limit), `signature`
- `terminal_verification_results`: EMV compliance byte string
- `last4`: Last 4 digits of card (this IS shown to you, for receipt purposes)
- `receipt_url`: Stripe-hosted receipt you can email/text to customer

---

## What You Need to Set Up

### Stripe Account Setup

1. **Create a Stripe account** at https://stripe.com
   - Complete identity verification (business or individual)
   - Add a bank account for payouts
   - This is required — Stripe is your payment processor

2. **Enable Stripe Terminal** in the Dashboard:
   - Go to Dashboard → Terminal → Locations
   - Create a location (physical address of your business)
   - This is required for Tap to Pay compliance

3. **Get your API Keys:**
   ```
   Dashboard → Developers → API Keys
   
   Publishable key: pk_live_... (goes in the Android app)
   Secret key:      sk_live_... (goes on your BACKEND only — never in the app!)
   ```

4. **Stripe Terminal Pricing (US):**
   - Tap to Pay on Android: **2.7% + $0.05** per transaction
   - No monthly fees for Terminal
   - No hardware cost (software only)

5. **Supported countries** (as of 2025):
   - USA ✅, UK ✅, Australia ✅, Canada (preview), most of EU ✅
   - Full list: https://stripe.com/terminal

---

### Android Requirements

Your Android device **must** meet ALL of these:

| Requirement | Minimum |
|-------------|---------|
| Android version | **Android 13** (API 33) or higher |
| NFC chip | Required (integrated, not USB) |
| Processor | ARM-based |
| Security patch | Within last 12 months |
| Google Play Services | Required |
| Hardware keystore | `FEATURE_HARDWARE_KEYSTORE` version ≥ 100 |
| Developer options | **Must be OFF** |
| Internet | Stable connection required |
| Screen recording | Must be OFF during PIN entry |
| Device rooted | Device must NOT be rooted |

**Tested phones that work:**
- Samsung Galaxy S22/S23/S24/S25, A53/A54/A55/A56
- Google Pixel 6/7/8/9/10
- OnePlus 11/12/13, Nord 3/4/5
- Motorola Edge 2023/2024
- Most Xiaomi 12/13/14 series

---

### Backend Server Setup

Your backend does 3 things:
1. Generate **Connection Tokens** (authenticates the app to your Stripe account)
2. Create **PaymentIntents** (tells Stripe the amount to charge)
3. Optionally capture (if you use manual capture mode)

**Required environment variables:**
```bash
STRIPE_SECRET_KEY=sk_live_...   # From Stripe Dashboard (NEVER commit this)
PORT=3000
```

**Install dependencies:**
```bash
cd server
npm install
```

**Start server:**
```bash
npm start
```

**API Endpoints:**
```
POST /connection-token    → returns { secret: "..." } for SDK auth
POST /create-payment      → body: { amount: 2500 } → returns PaymentIntent
POST /capture-payment     → body: { paymentIntentId: "pi_..." } → confirms
GET  /payment-status/:id  → returns full payment details
```

---

## Project Structure

```
nfc-tap-to-pay/
├── README.md                          ← You are here
├── android/                           ← Android app
│   └── app/src/main/java/com/taptopaydemo/
│       ├── MainActivity.kt            ← Entry point, SDK init
│       ├── payment/
│       │   ├── PaymentManager.kt      ← Core payment logic
│       │   └── ConnectionTokenProvider.kt ← Authenticates to Stripe
│       └── ui/
│           ├── ChargeFragment.kt      ← Payment UI
│           └── ReceiptFragment.kt     ← Post-payment receipt view
├── server/                            ← Node.js backend
│   ├── index.js                       ← Express API server
│   ├── package.json
│   └── .env.example                   ← Copy to .env and fill in keys
└── docs/
    └── payment-flow.md                ← Detailed flow diagrams
```

---

## Running the App

### Backend (run this first)
```bash
cd server
cp .env.example .env
# Edit .env and add your Stripe secret key
npm install
npm start
# Server runs on http://localhost:3000
```

### Android App
1. Open `android/` in Android Studio
2. Edit `app/src/main/res/values/strings.xml`:
   ```xml
   <string name="stripe_publishable_key">pk_live_YOUR_KEY_HERE</string>
   <string name="backend_url">https://your-server.com</string>
   ```
3. Build & run on a compatible Android device (not emulator — NFC required)
4. Grant NFC permission when prompted
5. Connect to Tap to Pay reader in the app settings

---

## Testing

Stripe provides a **test mode** that simulates real card taps without charging anyone.

```
Test publishable key: pk_test_...
Test secret key:      sk_test_...
```

In test mode, the Stripe SDK includes a **simulated card reader** — you tap a button instead of a real card, and can simulate approvals, declines, PIN entry, etc.

**Test card scenarios:**
| Simulated card | Result |
|---------------|--------|
| Visa (default) | Approved |
| Decline card | Declined |
| Insufficient funds | Declined with code |
| Requires PIN | PIN flow triggered |

Switch to live keys only when you're ready to charge real cards.

---

## Security Model

**Why you can't steal card numbers even if you try:**

1. The Stripe Terminal SDK uses **end-to-end encryption** — card data is encrypted with Stripe's hardware security modules (HSMs) before it even leaves the NFC read
2. Your app and backend never see the raw PAN (card number)
3. Stripe is **PCI DSS Level 1 compliant** — this certification covers your app too when using their SDK
4. The EMV cryptogram is **single-use** — replay attacks are impossible
5. PIN entry is protected: disabled if screen recording, accessibility services, or overlays are active

**What you ARE responsible for:**
- Securing your Stripe secret key (server-side only, use env vars)
- HTTPS on your backend
- Not logging card data (there is none, but don't log Stripe responses to public logs)

---

## Fees & Payouts

| Fee type | Amount (US) |
|----------|-------------|
| Per tap transaction | 2.7% + $0.05 |
| International cards | +1.5% |
| Currency conversion | +1% |
| Disputed charge (chargeback) | $15 fee + returned funds |
| Payout to bank | Free (standard 2-day) or Instant (1.5% fee) |

**Payout schedule:**
- Default: 2 business days after payment
- Configurable to: weekly, monthly, or manual
- New accounts: 7-day rolling reserve for first 30 days (fraud protection)

---

## FAQ

**Q: Do I need a business license?**
A: Stripe requires you to verify your identity and, for businesses, provide business info. A sole proprietorship is fine for small merchants.

**Q: What if the tap fails?**
A: The SDK handles retries automatically. If the card can't be read contactlessly (e.g., offline-PIN-only card in some countries), you'd need a physical card reader as fallback.

**Q: Can I use this internationally?**
A: Yes, in supported countries. The list includes USA, UK, Australia, most of the EU. Check https://stripe.com/terminal for the full current list.

**Q: What about Apple Pay / Google Pay?**
A: They work exactly the same — the customer taps their phone/watch, and from your side it's processed identically to a physical card tap.

**Q: How long until I get the money?**
A: Typically 2 business days after the transaction in the US. Your first few weeks may have a 7-day hold while Stripe assesses risk.

**Q: What's the maximum transaction amount for tap?**
A: Depends on region and card. In the US, transactions over ~$100 may require PIN entry. There's no hard limit — the bank decides.

**Q: What's a chargeback and how do I fight one?**
A: A chargeback is when a customer disputes a charge with their bank. You'll be notified via Stripe Dashboard and can submit evidence. EMV/NFC transactions have strong chargeback protection since the cryptogram proves the card was physically present.

---

## Resources

- [Stripe Terminal Docs](https://docs.stripe.com/terminal)
- [Tap to Pay on Android](https://docs.stripe.com/terminal/payments/setup-reader/tap-to-pay?platform=android)
- [EMV Contactless Spec](https://www.emvco.com/emv-technologies/emv-contactless-chip/)
- [Stripe Terminal SDK Changelog](https://github.com/stripe/stripe-terminal-android/blob/master/CHANGELOG.md)
- [Stripe Dashboard](https://dashboard.stripe.com)
