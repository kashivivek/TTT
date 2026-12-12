-- Admin console (R19): who is an admin, a first-party page log, and one stats function.
-- Run in the Supabase SQL editor. Safe to run again.

-- 1. Admins. Service role only (RLS on, no policies). Seeded with the owner's account.
create table if not exists public.app_admins (
  user_id    uuid primary key references auth.users(id) on delete cascade,
  created_at timestamptz not null default now()
);
alter table public.app_admins enable row level security;

insert into public.app_admins (user_id)
select id from auth.users where lower(email) = 'kashivivek@gmail.com'
on conflict do nothing;

-- 2. Page activity: one row per day + page + platform + visitor, with a view counter.
-- visitor = the signed-in user's id, or the nil uuid for all signed-out visitors (no identifier is kept for them).
create table if not exists public.page_activity (
  day      date    not null,
  path     text    not null,
  platform text    not null,
  visitor  uuid    not null,
  views    integer not null default 1,
  primary key (day, path, platform, visitor)
);
alter table public.page_activity enable row level security;
create index if not exists page_activity_visitor_idx on public.page_activity (visitor, day);

-- Called by the app on every screen change. Only known screens are accepted, so the table can't be flooded with junk paths.
create or replace function public.log_page_view(p_path text, p_platform text)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if p_platform is null or p_platform not in ('web', 'android', 'ios', 'tv') then return; end if;
  if p_path is null or not (
    p_path = any (array['/', '/about', '/account-deletion', '/admin', '/calendar', '/contact', '/forgot-password',
                        '/login', '/movie', '/privacy', '/profile', '/share', '/show', '/signup', '/terms',
                        '/update-password', '/welcome'])
    or p_path ~ '^/dashboard/[a-z]{1,20}$'
  ) then return; end if;

  insert into public.page_activity (day, path, platform, visitor)
  values ((now() at time zone 'utc')::date, p_path, p_platform, coalesce(auth.uid(), '00000000-0000-0000-0000-000000000000'))
  on conflict (day, path, platform, visitor) do update set views = public.page_activity.views + 1;
end;
$$;
revoke all on function public.log_page_view(text, text) from public;
grant execute on function public.log_page_view(text, text) to anon, authenticated;

-- 3. Stats for the admin console. Service role only: the API checks app_admins before calling it.
-- "Active on a day" = opened a screen (page_activity), signed in, marked something watched, rated, commented,
-- favorited or reacted with an emotion that day. Only days on or after the user's sign-up day count.
create or replace function public.admin_stats(p_days integer default 30)
returns jsonb
language plpgsql
security definer
set search_path = public, auth
as $$
declare
  today date := (now() at time zone 'utc')::date;
  span  integer := greatest(1, least(coalesce(p_days, 30), 365));
  since date;
  nil   uuid := '00000000-0000-0000-0000-000000000000';
  result jsonb;
begin
  since := today - (span - 1);

  create temporary table _users on commit drop as
    select id, email, created_at, (created_at at time zone 'utc')::date as signup_day
    from auth.users;

  create temporary table _act on commit drop as
    select distinct a.user_id, a.day
    from (
      select visitor as user_id, day from public.page_activity where visitor <> nil
      union all select user_id, (watched_at at time zone 'utc')::date from public.watch_history where watched_at is not null
      union all select user_id, (created_at at time zone 'utc')::date from public.user_comments
      union all select user_id, (created_at at time zone 'utc')::date from public.user_ratings
      union all select user_id, (created_at at time zone 'utc')::date from public.user_favorites
      union all select user_id, (created_at at time zone 'utc')::date from public.user_emotions
      union all select id, (last_sign_in_at at time zone 'utc')::date from auth.users where last_sign_in_at is not null
    ) a
    join _users u on u.id = a.user_id and a.day >= u.signup_day and a.day <= today;
  create index on _act (user_id, day);

  select jsonb_build_object(
    'generated_at', now(),
    'today', today,
    'range_days', span,
    'tracking_since', (select min(day) from public.page_activity),

    'totals', (select jsonb_build_object(
        'users', count(*),
        'new_today', count(*) filter (where signup_day = today),
        'new_7d', count(*) filter (where signup_day > today - 7),
        'new_30d', count(*) filter (where signup_day > today - 30),
        'new_range', count(*) filter (where signup_day >= since)
      ) from _users),

    'active', (select jsonb_build_object(
        'today', count(distinct user_id) filter (where day = today),
        'd7', count(distinct user_id) filter (where day > today - 7),
        'd30', count(distinct user_id) filter (where day > today - 30)
      ) from _act),

    -- Users who signed up before today: did they ever come back on a later day?
    'returning', (select jsonb_build_object(
        'eligible', count(*),
        'returned', count(*) filter (where exists (select 1 from _act a where a.user_id = u.id and a.day > u.signup_day)),
        'never_returned', count(*) filter (where not exists (select 1 from _act a where a.user_id = u.id and a.day > u.signup_day)),
        'never_tracked', count(*) filter (where not exists (select 1 from public.tracked_shows t where t.user_id = u.id)
                                           and not exists (select 1 from public.watch_history w where w.user_id = u.id))
      ) from _users u where u.signup_day < today),

    -- Rolling retention: of users who signed up at least N days ago, how many were active N or more days after sign-up.
    'retention', (select jsonb_object_agg(k, v) from (
        select 'd' || n as k, jsonb_build_object(
          'eligible', count(*),
          'retained', count(*) filter (where exists (select 1 from _act a where a.user_id = u.id and a.day >= u.signup_day + n))
        ) as v
        from (values (1), (7), (30)) as t(n)
        cross join _users u
        where u.signup_day <= today - n
        group by n
      ) r),

    -- Weekly cohorts (last 8 weeks): share of each week's sign-ups active in week 1, 2 and 4 after their sign-up week.
    'cohorts', coalesce((select jsonb_agg(c order by c.week desc) from (
        select w.week,
          count(*) as signups,
          count(*) filter (where exists (select 1 from _act a where a.user_id = u.id and a.day >= w.week + 7  and a.day < w.week + 14)) as w1,
          count(*) filter (where exists (select 1 from _act a where a.user_id = u.id and a.day >= w.week + 14 and a.day < w.week + 21)) as w2,
          count(*) filter (where exists (select 1 from _act a where a.user_id = u.id and a.day >= w.week + 28 and a.day < w.week + 35)) as w4
        from _users u
        cross join lateral (select date_trunc('week', u.signup_day)::date as week) w
        where u.signup_day >= date_trunc('week', today)::date - 7 * 7
        group by w.week
      ) c), '[]'::jsonb),

    'daily', (select jsonb_agg(jsonb_build_object(
        'day', d::date,
        'signups', (select count(*) from _users where signup_day = d::date),
        'active', (select count(distinct user_id) from _act where day = d::date)
      ) order by d) from generate_series(since, today, interval '1 day') d),

    'pages', coalesce((select jsonb_agg(p order by p.views desc) from (
        select path,
          sum(views)::int as views,
          count(distinct visitor) filter (where visitor <> nil) as users,
          coalesce(sum(views) filter (where visitor = nil), 0)::int as anon_views
        from public.page_activity where day >= since group by path
      ) p), '[]'::jsonb),

    'platforms', coalesce((select jsonb_agg(p order by p.views desc) from (
        select platform,
          sum(views)::int as views,
          count(distinct visitor) filter (where visitor <> nil) as users
        from public.page_activity where day >= since group by platform
      ) p), '[]'::jsonb),

    'features', jsonb_build_object(
      'episodes_marked', (select count(*) from public.watch_history where watched_at >= since),
      'users_marking',   (select count(distinct user_id) from public.watch_history where watched_at >= since),
      'ratings',         (select count(*) from public.user_ratings where created_at >= since),
      'comments',        (select count(*) from public.user_comments where created_at >= since),
      'reactions',       (select count(*) from public.comment_reactions where created_at >= since),
      'favorites',       (select count(*) from public.user_favorites where created_at >= since),
      'emotions',        (select count(*) from public.user_emotions where created_at >= since),
      'badges',          (select count(*) from public.user_badges where earned_at >= since),
      'lists_created',   (select count(*) from public.custom_lists where created_at >= since),
      'feedback',        (select count(*) from public.site_feedback where created_at >= since),
      'deletions',       (select count(*) from public.account_deletions where created_at >= since),
      'titles_tracked',  (select count(*) from public.tracked_shows),
      'users_tracking',  (select count(distinct user_id) from public.tracked_shows),
      'email_alerts_on', (select count(*) from public.notification_preferences where email_enabled),
      'push_alerts_on',  (select count(*) from public.notification_preferences where push_enabled),
      'push_devices',    coalesce((select jsonb_object_agg(platform, n) from (
                            select platform, count(*) as n from public.push_subscriptions group by platform) s), '{}'::jsonb)
    ),

    'recent_users', coalesce((select jsonb_agg(r order by r.created_at desc) from (
        select u.email, u.created_at,
          (select max(day) from _act a where a.user_id = u.id) as last_active,
          (select count(*) from _act a where a.user_id = u.id) as active_days,
          (select count(*) from public.watch_history w where w.user_id = u.id) as episodes,
          (select count(*) from public.tracked_shows t where t.user_id = u.id) as titles
        from _users u order by u.created_at desc limit 25
      ) r), '[]'::jsonb),

    'top_users', coalesce((select jsonb_agg(r order by r.active_days desc, r.episodes desc) from (
        select u.email,
          (select count(*) from _act a where a.user_id = u.id and a.day >= since) as active_days,
          (select count(*) from public.watch_history w where w.user_id = u.id and w.watched_at >= since) as episodes
        from _users u
        where exists (select 1 from _act a where a.user_id = u.id and a.day >= since)
        order by 2 desc, 3 desc limit 10
      ) r), '[]'::jsonb)
  ) into result;

  return result;
end;
$$;
revoke all on function public.admin_stats(integer) from public, anon, authenticated;
grant execute on function public.admin_stats(integer) to service_role;
