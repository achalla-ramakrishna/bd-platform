import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { api, canEditPipeline, canManageNetwork, type Me } from '../lib/api';
import { formatDate } from '../lib/format';
import { ErrorNote } from './gtn';

/** GCC Pulse (ADR-0028): GCC news and events from public sources, and posts people share. */
export type PulseKind = 'NEW_CENTRE' | 'EXPANSION' | 'LEADERSHIP' | 'HIRING' | 'EVENT' | 'DEAL' | 'OTHER';

export const PULSE_KINDS: Record<PulseKind, { label: string; icon: string; tone: string }> = {
  NEW_CENTRE: { label: 'New centre', icon: '🏢', tone: 'good' },
  EXPANSION: { label: 'Expansion', icon: '📈', tone: 'good' },
  LEADERSHIP: { label: 'Leadership', icon: '👤', tone: 'accent' },
  HIRING: { label: 'Hiring', icon: '🧑‍💻', tone: 'accent' },
  EVENT: { label: 'Event', icon: '📅', tone: 'warn' },
  DEAL: { label: 'Deal or partnership', icon: '🤝', tone: 'accent' },
  OTHER: { label: 'News', icon: '📰', tone: '' },
};

export interface PulseItem {
  id: number; kind: PulseKind; title: string; summary?: string | null; company?: string | null; city?: string | null;
  happenedOn?: string | null; eventOn?: string | null; url?: string | null; sourceName?: string | null;
  whyItMatters?: string | null; accountId?: number | null; accountName?: string | null; origin: 'SWEEP' | 'SHARED';
  sharedBy?: string | null; createdAt: string;
}

export interface PulseFeed {
  items: PulseItem[]; cities: string[]; enabled: boolean; refreshesLeftToday: number; lastSweepAt?: string | null;
  lastSweepError?: string | null;
}

export function PulseCard({ item, me, compact }: { item: PulseItem; me: Me; compact?: boolean }) {
  const queryClient = useQueryClient();
  const k = PULSE_KINDS[item.kind] ?? PULSE_KINDS.OTHER;
  const hide = useMutation({
    mutationFn: () => api.del<void>(`/pulse/${item.id}`),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['pulse'] }),
  });
  const when = item.kind === 'EVENT' && item.eventOn ? `on ${formatDate(item.eventOn)}` : item.happenedOn ? formatDate(item.happenedOn) : '';
  const leadLink = `/leads/new?company=${encodeURIComponent(item.company ?? '')}&city=${encodeURIComponent(item.city ?? '')}`
    + `&detail=${encodeURIComponent('GCC Pulse: ' + item.title)}`;
  return (
    <article className={`pulse-card ${compact ? 'compact' : ''}`}>
      <div className="pulse-icon" aria-hidden="true">{k.icon}</div>
      <div className="pulse-body">
        <div className="pulse-meta">
          <span className={`pill ${k.tone}`}>{k.label}</span>
          {item.city && <span className="muted small">{item.city}</span>}
          {when && <span className="muted small">· {when}</span>}
          {item.origin === 'SHARED' && <span className="muted small">· shared by {item.sharedBy}</span>}
        </div>
        <h3>{item.url ? <a href={item.url} target="_blank" rel="noreferrer">{item.title}</a> : item.title}</h3>
        {!compact && item.summary && <p className="small">{item.summary}</p>}
        {item.whyItMatters && <p className="small pulse-why">💡 {item.whyItMatters}</p>}
        {!compact && (
          <div className="actions">
            {item.accountId
              ? <Link className="button secondary" to={`/accounts/${item.accountId}`}>Open {item.accountName}</Link>
              : canEditPipeline(me) && item.company && item.kind !== 'EVENT' && <Link className="button secondary" to={leadLink}>Add as a lead</Link>}
            {item.kind === 'EVENT' && <Link className="button secondary" to="/events">Plan it in Conferences</Link>}
            {item.url && <a className="small" href={item.url} target="_blank" rel="noreferrer">Source{item.sourceName ? `: ${item.sourceName}` : ''}</a>}
            {canManageNetwork(me) && (
              <button type="button" className="link-plain" disabled={hide.isPending} onClick={() => hide.mutate()}>Hide</button>
            )}
          </div>
        )}
      </div>
    </article>
  );
}

export function PulsePage({ me }: { me: Me }) {
  const queryClient = useQueryClient();
  const [kind, setKind] = useState('');
  const [city, setCity] = useState('');
  const feed = useQuery({
    queryKey: ['pulse', kind, city],
    queryFn: () => api.get<PulseFeed>(`/pulse?kind=${kind}&city=${encodeURIComponent(city)}`),
  });
  const refresh = useMutation({
    mutationFn: () => api.post<{ found: number; added: number; error?: string | null }>('/pulse/refresh', {}),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['pulse'] }),
  });
  const [sharing, setSharing] = useState(false);
  if (feed.isPending) return <p className="muted">Loading…</p>;
  if (feed.error) return <div className="notice bad">{feed.error.message}</div>;
  const f = feed.data;
  const events = f.items.filter((i) => i.kind === 'EVENT');
  const news = f.items.filter((i) => i.kind !== 'EVENT');
  return (
    <>
      <div className="title-row">
        <div>
          <h1>GCC Pulse</h1>
          <p className="lead">What's happening in the GCC world: new centres, expansions, leadership moves, hiring and events, gathered every
            weekday morning from public news and event sites, plus what your team shares. Each item says why it matters and links its source.</p>
        </div>
        <div className="actions">
          {canEditPipeline(me) && <button type="button" style={{ marginTop: 22 }} onClick={() => setSharing(!sharing)}>Share news</button>}
          {canEditPipeline(me) && f.enabled && (
            <button type="button" className="secondary" style={{ marginTop: 22 }} disabled={refresh.isPending || f.refreshesLeftToday === 0}
              onClick={() => refresh.mutate()}>{refresh.isPending ? 'Looking…' : 'Refresh now'}</button>
          )}
        </div>
      </div>
      {refresh.data && (
        <div className={`notice ${refresh.data.error ? 'warn' : 'good'}`} role="status">
          {refresh.data.error ?? `Found ${refresh.data.found}; ${refresh.data.added} new.`}</div>
      )}
      <ErrorNote error={refresh.error} />
      {!f.enabled && <div className="notice warn">The morning sweep needs ANTHROPIC_API_KEY. You can still share news by hand.</div>}
      {sharing && <ShareNews enabled={f.enabled} onDone={() => setSharing(false)} />}

      <div className="pulse-filters">
        <select aria-label="Kind" value={kind} onChange={(e) => setKind(e.target.value)}>
          <option value="">All kinds</option>
          {(Object.keys(PULSE_KINDS) as PulseKind[]).map((k) => <option key={k} value={k}>{PULSE_KINDS[k].label}</option>)}
        </select>
        <select aria-label="City" value={city} onChange={(e) => setCity(e.target.value)}>
          <option value="">All cities</option>
          {f.cities.map((c) => <option key={c} value={c}>{c}</option>)}
        </select>
        <span className="muted small">{f.lastSweepAt ? `Last updated ${formatDate(f.lastSweepAt)}` : 'Not updated yet'}
          {f.lastSweepError ? ` · last sweep: ${f.lastSweepError}` : ''}</span>
      </div>

      <div className="pulse-layout">
        <section aria-label="News">
          <h2>News</h2>
          {news.length === 0 && <p className="muted">No news yet. {f.enabled ? 'The sweep runs at 6:15 every weekday morning.' : ''} Share a post you saw.</p>}
          <div className="pulse-list">{news.map((i) => <PulseCard key={i.id} item={i} me={me} />)}</div>
        </section>
        <aside aria-label="Events">
          <h2>Coming up</h2>
          {events.length === 0 && <p className="muted small">No GCC events found yet.</p>}
          <div className="pulse-list">{events.map((i) => <PulseCard key={i.id} item={i} me={me} />)}</div>
        </aside>
      </div>
      <p className="muted small">LinkedIn is never read by BeeDi. To add something you saw on LinkedIn, copy the post and use Share news.</p>
    </>
  );
}

function ShareNews({ enabled, onDone }: { enabled: boolean; onDone: () => void }) {
  const queryClient = useQueryClient();
  const [text, setText] = useState('');
  const [url, setUrl] = useState('');
  const [title, setTitle] = useState('');
  const [company, setCompany] = useState('');
  const [city, setCity] = useState('');
  const [kind, setKind] = useState<PulseKind>('OTHER');
  const share = useMutation({
    mutationFn: () => api.post<PulseItem>('/pulse/share', { text: text || null, url: url || null, title: title || null, company, city, kind }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['pulse'] });
      onDone();
    },
  });
  return (
    <section className="form" aria-label="Share news">
      <label className="wide">{enabled ? 'Paste the post or article (BeeDi reads only what you paste)' : 'What happened'}
        <textarea rows={4} value={text} onChange={(e) => setText(e.target.value)} /></label>
      <div className="grid">
        <label>Link (optional)<input value={url} onChange={(e) => setUrl(e.target.value)} placeholder="https://…" /></label>
        {!enabled && (
          <>
            <label>Headline<input value={title} onChange={(e) => setTitle(e.target.value)} required /></label>
            <label>Company<input value={company} onChange={(e) => setCompany(e.target.value)} /></label>
            <label>City<input value={city} onChange={(e) => setCity(e.target.value)} /></label>
            <label>Kind
              <select value={kind} onChange={(e) => setKind(e.target.value as PulseKind)}>
                {(Object.keys(PULSE_KINDS) as PulseKind[]).map((k) => <option key={k} value={k}>{PULSE_KINDS[k].label}</option>)}
              </select>
            </label>
          </>
        )}
      </div>
      <div className="actions">
        <button type="button" disabled={share.isPending || (!text.trim() && !title.trim())} onClick={() => share.mutate()}>
          {share.isPending ? 'Reading…' : 'Add to Pulse'}</button>
        <button type="button" className="secondary" onClick={onDone}>Cancel</button>
      </div>
      <ErrorNote error={share.error} />
    </section>
  );
}
