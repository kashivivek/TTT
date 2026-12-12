-- Trivia Party (R21): count the new screens in the admin console, and log finished games.
-- Run in the Supabase SQL editor. Safe to run again.

-- 1. Accept the two new screens (/party = host on the TV, /play = phone controller).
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
                        '/login', '/movie', '/party', '/play', '/privacy', '/profile', '/share', '/show', '/signup',
                        '/terms', '/update-password', '/welcome'])
    or p_path ~ '^/dashboard/[a-z]{1,20}$'
  ) then return; end if;

  insert into public.page_activity (day, path, platform, visitor)
  values ((now() at time zone 'utc')::date, p_path, p_platform, coalesce(auth.uid(), '00000000-0000-0000-0000-000000000000'))
  on conflict (day, path, platform, visitor) do update set views = public.page_activity.views + 1;
end;
$$;
revoke all on function public.log_page_view(text, text) from public;
grant execute on function public.log_page_view(text, text) to anon, authenticated;

-- 2. One row per finished game (no player names or ids). Service role reads it for the admin console.
create table if not exists public.trivia_games (
  id         bigint generated always as identity primary key,
  created_at timestamptz not null default now(),
  host_id    uuid references auth.users(id) on delete set null,
  pack       text not null,
  players    integer not null,
  questions  integer not null,
  platform   text not null
);
alter table public.trivia_games enable row level security;
create index if not exists trivia_games_created_idx on public.trivia_games (created_at);

create or replace function public.log_trivia_game(p_pack text, p_players integer, p_questions integer, p_platform text)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if p_pack is null or p_pack !~ '^[a-z-]{1,20}$' then return; end if;
  if p_players is null or p_players < 1 or p_players > 50 then return; end if;
  if p_questions is null or p_questions < 1 or p_questions > 30 then return; end if;
  if p_platform is null or p_platform not in ('web', 'android', 'ios', 'tv') then return; end if;
  insert into public.trivia_games (host_id, pack, players, questions, platform)
  values (auth.uid(), p_pack, p_players, p_questions, p_platform);
end;
$$;
revoke all on function public.log_trivia_game(text, integer, integer, text) from public;
grant execute on function public.log_trivia_game(text, integer, integer, text) to anon, authenticated;
