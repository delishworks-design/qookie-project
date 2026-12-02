import "jsr:@supabase/functions-js/edge-runtime.d.ts";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);

  try {
    const secret = Deno.env.get("PAYMONGO_SECRET_KEY");
    if (!secret) return json({ error: "Missing PAYMONGO_SECRET_KEY" }, 500);

    const { orderId, uid, amount, description, paymentMethodTypes, successUrl, cancelUrl } = await req.json();
    const pesoAmount = Number(amount);
    if (!Number.isFinite(pesoAmount) || pesoAmount <= 0) return json({ error: "Invalid amount" }, 400);

    const centavos = Math.round(pesoAmount * 100);
    const types = Array.isArray(paymentMethodTypes) && paymentMethodTypes.length
      ? paymentMethodTypes
      : ["gcash", "qrph"];

    const payload = {
      data: {
        attributes: {
          send_email_receipt: false,
          show_description: true,
          show_line_items: true,
          description: description || `KAPEtid Order ${orderId || uid || ""}`.trim(),
          line_items: [
            {
              currency: "PHP",
              amount: centavos,
              name: description || `Order ${orderId || uid || "KAPEtid"}`,
              quantity: 1,
            },
          ],
          payment_method_types: types,
          reference_number: String(uid || orderId || Date.now()),
          success_url: successUrl || "https://delishworks-design.github.io/qookie-project/menu.html?paid=1",
          cancel_url: cancelUrl || "https://delishworks-design.github.io/qookie-project/menu.html?cancelled=1",
        },
      },
    };

    const res = await fetch("https://api.paymongo.com/v1/checkout_sessions", {
      method: "POST",
      headers: {
        "Authorization": "Basic " + btoa(secret + ":"),
        "Content-Type": "application/json",
        "Accept": "application/json",
      },
      body: JSON.stringify(payload),
    });

    const data = await res.json();
    if (!res.ok) return json({ error: "PayMongo error", details: data }, res.status);

    const attr = data?.data?.attributes || {};
    return json({
      checkoutUrl: attr.checkout_url,
      checkoutSessionId: data?.data?.id,
      referenceNumber: attr.reference_number,
      paymentIntentId: attr.payment_intent?.id || null,
      status: attr.status,
    });
  } catch (e) {
    return json({ error: e?.message || "Server error" }, 500);
  }
});
