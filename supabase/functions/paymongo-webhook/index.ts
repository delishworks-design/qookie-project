import "jsr:@supabase/functions-js/edge-runtime.d.ts";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type, paymongo-signature",
};

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

async function supaToken() {
  const SB_KEY = Deno.env.get("SB_ANON_KEY") || Deno.env.get("SUPABASE_ANON_KEY");
  const refresh = Deno.env.get("SB_QREF") || "m4kydkh7qwbe";
  const res = await fetch("https://vggaswbjsmyvfheofnnj.supabase.co/auth/v1/token?grant_type=refresh_token", {
    method: "POST",
    headers: { apikey: SB_KEY!, "Content-Type": "application/json" },
    body: JSON.stringify({ refresh_token: refresh }),
  });
  const j = await res.json();
  if (!res.ok) throw new Error(j?.error_description || j?.msg || "Supabase token failed");
  return { at: j.access_token, key: SB_KEY! };
}

async function patchOrderPaid(uid: string, amount: number) {
  const { at, key } = await supaToken();
  const q = "https://vggaswbjsmyvfheofnnj.supabase.co/rest/v1/bloom_data?select=doc,rev&user_id=eq.b74f06cf-0b89-4af2-9b5a-bc9d62d0bd53";
  const r = await fetch(q, { headers: { apikey: key, Authorization: "Bearer " + at } });
  const rows = await r.json();
  const row = rows?.[0];
  if (!row) throw new Error("Queue row not found");
  const doc = row.doc || {};
  const orders = Array.isArray(doc.orders) ? doc.orders : [];
  const statuses = doc.statuses && typeof doc.statuses === "object" ? doc.statuses : {};
  let found = false;
  for (const o of orders) {
    if (String(o.uid) === String(uid)) {
      o.paidAt = new Date().toISOString();
      o.paymentStatus = "paid";
      o.payment = o.payment || { type: "paymongo", amount };
      o.status = o.status === "pending" ? "preparing" : (o.status || "preparing");
      o.statusAt = o.statusAt || o.paidAt;
      statuses[String(uid)] = { status: o.status, statusAt: o.statusAt };
      found = true;
      break;
    }
  }
  if (!found) {
    statuses[String(uid)] = { status: "preparing", statusAt: new Date().toISOString(), paidAt: new Date().toISOString(), paymentStatus: "paid" };
  }
  const patch = await fetch("https://vggaswbjsmyvfheofnnj.supabase.co/rest/v1/bloom_data?user_id=eq.b74f06cf-0b89-4af2-9b5a-bc9d62d0bd53&rev=eq." + row.rev, {
    method: "PATCH",
    headers: { apikey: key, Authorization: "Bearer " + at, "Content-Type": "application/json", Prefer: "return=representation" },
    body: JSON.stringify({ doc: { ...doc, orders, statuses }, rev: Number(row.rev) + 1 }),
  });
  const out = await patch.json();
  if (!patch.ok) throw new Error(JSON.stringify(out));
  return { found, rev: Number(row.rev) + 1 };
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);

  try {
    const raw = await req.text();
    const event = JSON.parse(raw);
    const attr = event?.data?.attributes;
    const type = attr?.type;
    const data = attr?.data?.attributes || {};
    const ref = data.reference_number || data.description || "";
    const uid = String(ref).match(/\b\d{10,}\w*\b/)?.[0] || data.reference_number;
    const amount = Number(data.amount || data.payments?.[0]?.attributes?.amount || 0) / 100;

    if (type === "checkout_session.payment.paid" || type === "payment.paid") {
      if (uid) await patchOrderPaid(String(uid), amount);
      return json({ received: true, type, uid, amount });
    }
    console.log("PayMongo webhook ignored", type);
    return json({ received: true, type, ignored: true });
  } catch (e) {
    console.error(e);
    return json({ error: e?.message || "Bad webhook" }, 400);
  }
});
