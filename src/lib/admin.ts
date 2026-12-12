import type { SupabaseClient } from "@supabase/supabase-js";
import { getAdminClient, getUserFromRequest, type AuthedUser } from "./server-auth";

/** Returns the signed-in user and a service-role client if they are in app_admins, else null. */
export async function getAdmin(request: Request): Promise<{ user: AuthedUser; admin: SupabaseClient } | null> {
  const user = await getUserFromRequest(request);
  if (!user) return null;
  const admin = getAdminClient();
  if (!admin) return null;
  const { data, error } = await admin.from("app_admins").select("user_id").eq("user_id", user.id).maybeSingle();
  if (error || !data) return null;
  return { user, admin };
}
