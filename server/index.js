require('dotenv').config();
const express = require('express');
const Stripe = require('stripe');

const app = express();
const stripe = Stripe(process.env.STRIPE_SECRET_KEY);

app.use(express.json());

/**
 * Connection Token endpoint
 * The Android SDK calls your backend for a connection token to authenticate
 * itself as belonging to YOUR Stripe account.
 * This is called once on app startup, and whenever the token expires.
 */
app.post('/connection-token', async (req, res) => {
  try {
    const connectionToken = await stripe.terminal.connectionTokens.create();
    res.json({ secret: connectionToken.secret });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

/**
 * Create Payment Intent
 * Before the customer taps, you tell Stripe what amount to charge.
 * Stripe holds this intent open while the card is read.
 *
 * Body: { amount: 2500 }  ← amount in CENTS (2500 = $25.00)
 */
app.post('/create-payment', async (req, res) => {
  const { amount, currency = 'usd', description = '' } = req.body;

  if (!amount || amount < 50) {
    return res.status(400).json({ error: 'Amount must be at least 50 cents' });
  }

  try {
    const paymentIntent = await stripe.paymentIntents.create({
      amount,
      currency,
      description,
      payment_method_types: ['card_present'],
      capture_method: 'automatic', // charge immediately after tap
    });

    res.json({
      id: paymentIntent.id,
      client_secret: paymentIntent.client_secret,
      status: paymentIntent.status,
      amount: paymentIntent.amount,
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

/**
 * Capture Payment
 * Called after the SDK has collected the payment method (after the card tap).
 * This finalizes the charge and sends the authorization to the card network.
 * Money is now committed — the customer's card is charged.
 *
 * Body: { paymentIntentId: "pi_3ABC..." }
 */
app.post('/capture-payment', async (req, res) => {
  const { paymentIntentId } = req.body;

  try {
    const paymentIntent = await stripe.paymentIntents.capture(paymentIntentId);

    const charge = paymentIntent.charges?.data?.[0];

    res.json({
      id: paymentIntent.id,
      status: paymentIntent.status,         // "succeeded"
      amount: paymentIntent.amount,
      currency: paymentIntent.currency,
      receipt_url: charge?.receipt_url,
      authorization_code: charge?.payment_method_details?.card_present?.receipt?.authorization_code,
      card_brand: charge?.payment_method_details?.card_present?.brand,  // "visa"
      card_last4: charge?.payment_method_details?.card_present?.last4,  // "4242"
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

/**
 * Get Payment Status
 * Look up the full details of a completed payment.
 * Useful for receipts, records, and debugging.
 */
app.get('/payment-status/:id', async (req, res) => {
  try {
    const paymentIntent = await stripe.paymentIntents.retrieve(req.params.id, {
      expand: ['charges.data.payment_method_details'],
    });

    res.json(paymentIntent);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

const PORT = process.env.PORT || 3000;
app.listen(PORT, () => {
  console.log(`💳 Tap-to-Pay backend running on port ${PORT}`);
  console.log(`   Stripe mode: ${process.env.STRIPE_SECRET_KEY?.startsWith('sk_live') ? '🟢 LIVE' : '🟡 TEST'}`);
});
