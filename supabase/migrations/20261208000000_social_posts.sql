-- Social auto-post (R18): daily drafts for Instagram + Facebook. Service role only (RLS on, no policies).
create table if not exists public.social_posts (
  id            uuid primary key default gen_random_uuid(),
  post_date     date not null,
  region        text not null default 'US',
  format        text not null,
  payload       jsonb not null,
  caption       text not null,
  hashtags      text[] not null default '{}',
  status        text not null default 'draft'
                check (status in ('draft','approved','published','skipped','failed','removed')),
  results       jsonb not null default '{}',
  created_at    timestamptz not null default now(),
  published_at  timestamptz,
  unique (post_date, region)
);
alter table public.social_posts enable row level security;

-- Titles we must never post (takedown requests, sensitive titles).
create table if not exists public.social_blocklist (
  tmdb_id    integer primary key,
  media_type text,
  reason     text,
  created_at timestamptz not null default now()
);
alter table public.social_blocklist enable row level security;
