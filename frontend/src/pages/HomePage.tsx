import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link } from 'react-router';
import { api, canEditPipeline, LEAD_SOURCE_LABELS, type LeadSource, type Me } from '../lib/api';
import { formatDate, formatInr } from '../lib/format';
import { ErrorNote } from './gtn';
import { PulseCard, type PulseItem } from './PulsePage';

/** Home (ADR-0029): the morning dashboard: real numbers, an AI read, today's moves and GCC Pulse. */
interface Kpi { key: string; label: string; value: number; previous?: number | null; amountInr?: number | null; hint?: string | null; link: string }
interface Brief {
  headline: string;
  insights: { kind: 'WIN' | 'RISK' | 'OPPORTUNITY' | 'TREND'; text: string }[];
  moves: { text: string; link: string }[];
}
export interface Dashboard {
  scope: 'TEAM' | 'MINE';
  canSeeTeam: boolean;
  name: string;
  day: string;
  kpis: Kpi[];
  waiting: { replies: number; overdueSteps: number; gtnDue: number; queueToday: number; callsThisWeek: number };
  activity: { day: string; touches: number }[];
  streak: number;
  funnel: { code: string; label: string; count: number; valueInr: number }[];
  sources: { source: string; leads: number; won: number }[];
  atRisk: { id: number; name: string; accountName: string; stageLabel: string; valueInr?: number | null; ownerName: string; idleDays: number }[];
  brief: Brief;
  briefSource: 'AI' | 'RULES';
  refreshesLeft: number;
  pulse: PulseItem[];
  events: PulseItem[];
}

const INSIGHT_STYLE: Record<Brief['insights'][number]['kind'], { icon: string; label: string; tone: string }> = {
  WIN: { icon: '🏆', label: 'Win', tone: 'good' },
  RISK: { icon: '⚠️', label: 'Risk', tone: 'bad' },
  OPPORTUNITY: { icon: '🎯', label: 'Opportunity', tone: 'accent' },
  TREND: { icon: '📊', label: 'Trend', tone: '' },
};

function greeting(): string {
  const h = new Date().getHours();
  return h < 12 ? 'Good morning' : h < 17 ? 'Good afternoon' : 'Good evening';
}

/** Compact rupees: ₹12.5 L, ₹1.2 Cr. */
export function shortInr(v?: number | null): string {
  if (v == null) return '—';
  if (v >= 1e7) return `₹${(v / 1e7).toFixed(v >= 1e8 ? 0 : 1)} Cr`;
  if (v >= 1e5) return `₹${(v / 1e5).toFixed(v >= 1e6 ? 0 : 1)} L`;
  return formatInr(v);
}

function Delta({ value, previous }: { value: number; previous?: number | null }) {
  if (previous == null) return null;
  const diff = value - previous;
  if (diff === 0) return <span className="delta flat">= last week</span>;
  return <span className={`delta ${diff > 0 ? 'up' : 'down'}`}>{diff > 0 ? '▲' : '▼'} {Math.abs(diff)} vs last week</span>;
}

export function HomePage({ me }: { me: Me }) {
  const queryClient = useQueryClient();
  const [scope, setScope] = useState<'TEAM' | 'MINE' | ''>('');
  const home = useQuery({ queryKey: ['home', scope], queryFn: () => api.get<Dashboard>(`/home${scope ? `?scope=${scope}` : ''}`) });
  const refresh = useMutation({
    mutationFn: () => api.post<Dashboard>(`/home/refresh${scope ? `?scope=${scope}` : ''}`, {}),
    onSuccess: (d) => queryClient.setQueryData(['home', scope], d),
  });
  if (home.isPending) return <p className="muted">Getting your day ready…</p>;
  if (home.error) return <div className="notice bad">{home.error.message}</div>;
  const d = home.data;
  const first = d.name.split(/\s+/)[0];
  const max = Math.max(1, ...d.activity.map((a) => a.touches));
  const funnelMax = Math.max(1, ...d.funnel.map((s) => s.count));
  const w = d.waiting;
  const waiting = [
    { n: w.replies, label: 'replies to answer', link: '/replies', icon: '💬' },
    { n: w.callsThisWeek, label: 'calls in the next 7 days', link: '/calls', icon: '📞' },
    { n: w.overdueSteps, label: 'overdue next steps', link: '/conversations', icon: '⏰' },
    { n: w.queueToday, label: 'people in today\'s queue', link: '/prospecting', icon: '🎯' },
    { n: w.gtnDue, label: 'network contacts due', link: '/network', icon: '🤝' },
  ];
  return (
    <div className="home">
      <section className="home-hero">
        <div>
          <div className="home-date">{formatDate(d.day)}{d.streak > 1 && <span className="streak">🔥 {d.streak}-day streak</span>}</div>
          <h1>{greeting()}, {first}</h1>
          <p className="home-headline">{d.brief.headline}</p>
          <div className="home-tags">
            <span className="pill">{d.briefSource === 'AI' ? '✨ AI read of your numbers' : 'Today\'s moves'}</span>
            {d.canSeeTeam && (
              <span className="segmented" role="group" aria-label="Whose numbers">
                <button type="button" className={d.scope === 'TEAM' ? 'on' : ''} onClick={() => setScope('TEAM')}>Team</button>
                <button type="button" className={d.scope === 'MINE' ? 'on' : ''} onClick={() => setScope('MINE')}>Mine</button>
              </span>
            )}
            {d.refreshesLeft > 0 && (
              <button type="button" className="link-plain" disabled={refresh.isPending} onClick={() => refresh.mutate()}>
                {refresh.isPending ? 'Reading…' : 'Read again'}</button>
            )}
          </div>
          <ErrorNote error={refresh.error} />
        </div>
        {canEditPipeline(me) && (
          <div className="home-cta">
            <Link className="button" to="/leads/new">+ New lead</Link>
            <Link className="button secondary" to="/pulse">GCC Pulse</Link>
          </div>
        )}
      </section>

      <section aria-label="Today's moves">
        <h2>Today's moves</h2>
        <div className="moves">
          {d.brief.moves.map((m, i) => (
            <Link key={i} className="move" to={m.link}>
              <span className="move-n">{i + 1}</span><span>{m.text}</span><span className="move-go" aria-hidden="true">→</span>
            </Link>
          ))}
        </div>
      </section>

      <section className="kpis" aria-label="Numbers">
        {d.kpis.map((k) => (
          <Link key={k.key} className="kpi" to={k.link}>
            <div className="kpi-label">{k.label}</div>
            <div className="kpi-value">{k.amountInr != null && k.key !== 'LEADS' ? shortInr(k.amountInr) : k.value}</div>
            <div className="kpi-sub">
              {k.key === 'PIPELINE' && <span className="muted">{k.value} open deals, weighted</span>}
              {k.key === 'WON' && <span className="muted">{k.value} deal{k.value === 1 ? '' : 's'}</span>}
              <Delta value={k.value} previous={k.previous} />
            </div>
          </Link>
        ))}
      </section>

      {d.brief.insights.length > 0 && (
        <section className="insights" aria-label="Insights">
          {d.brief.insights.map((i, n) => {
            const s = INSIGHT_STYLE[i.kind] ?? INSIGHT_STYLE.TREND;
            return <div key={n} className={`insight ${s.tone}`}><span className="insight-icon">{s.icon}</span><span><strong>{s.label}.</strong> {i.text}</span></div>;
          })}
        </section>
      )}

      <div className="home-grid">
        <div className="home-main">
          <section className="panel" aria-label="Activity">
            <h2>Outreach, last 14 days</h2>
            <div className="bars" role="img" aria-label={`Touches per day: ${d.activity.map((a) => a.touches).join(', ')}`}>
              {d.activity.map((a) => (
                <div key={a.day} className="bar-col" title={`${formatDate(a.day)}: ${a.touches}`}>
                  <div className="bar" style={{ height: `${(a.touches / max) * 100}%` }} />
                  <div className="bar-day">{new Date(a.day).toLocaleDateString(undefined, { weekday: 'narrow' })}</div>
                </div>
              ))}
            </div>
          </section>

          <section className="panel" aria-label="Pipeline">
            <h2>Pipeline by stage</h2>
            {d.funnel.map((s) => (
              <div key={s.code} className="funnel-row">
                <span className="funnel-label">{s.label}</span>
                <div className="funnel-track"><div className="funnel-bar" style={{ width: `${(s.count / funnelMax) * 100}%` }} /></div>
                <span className="funnel-n">{s.count}{s.valueInr > 0 && <span className="muted small"> · {shortInr(s.valueInr)}</span>}</span>
              </div>
            ))}
          </section>

          <section className="panel" aria-label="Where leads come from">
            <h2>Where leads come from <span className="muted small">(90 days)</span></h2>
            {d.sources.length === 0 && <p className="muted small">No leads yet. Add one with New lead.</p>}
            <div className="sources">
              {d.sources.map((s) => (
                <div key={s.source} className="source">
                  <div className="source-n">{s.leads}</div>
                  <div className="small">{LEAD_SOURCE_LABELS[s.source as LeadSource] ?? 'Not recorded'}</div>
                  {s.won > 0 && <div className="small good-text">{s.won} won</div>}
                </div>
              ))}
            </div>
          </section>

          {d.atRisk.length > 0 && (
            <section className="panel" aria-label="Deals at risk">
              <h2>Deals going quiet</h2>
              <ul className="plain-list">
                {d.atRisk.map((a) => (
                  <li key={a.id}>
                    <Link to={`/opportunities/${a.id}`}><strong>{a.name}</strong></Link> <span className="muted small">{a.accountName} · {a.stageLabel}
                      {a.valueInr ? ` · ${shortInr(a.valueInr)}` : ''} · {a.ownerName}</span>
                    <span className="pill bad">{a.idleDays} days quiet</span>
                  </li>
                ))}
              </ul>
            </section>
          )}
        </div>

        <aside className="home-side">
          <section className="panel" aria-label="Waiting for you">
            <h2>Waiting for you</h2>
            {waiting.map((x) => (
              <Link key={x.link} className={`waiting ${x.n === 0 ? 'zero' : ''}`} to={x.link}>
                <span>{x.icon}</span><span className="waiting-n">{x.n}</span><span>{x.label}</span>
              </Link>
            ))}
          </section>

          <section className="panel" aria-label="GCC Pulse">
            <div className="title-row"><h2>GCC Pulse</h2><Link className="small" to="/pulse" style={{ marginTop: 22 }}>All news →</Link></div>
            {d.pulse.length === 0 && <p className="muted small">No GCC news yet. It's gathered every weekday morning; share what you see on the Pulse page.</p>}
            <div className="pulse-list">{d.pulse.slice(0, 5).map((p) => <PulseCard key={p.id} item={p} me={me} compact />)}</div>
            {d.events.length > 0 && (
              <>
                <h3 className="side-h">Coming up</h3>
                <ul className="plain-list">
                  {d.events.map((e) => (
                    <li key={e.id}>📅 {e.url ? <a href={e.url} target="_blank" rel="noreferrer">{e.title}</a> : e.title}
                      <span className="muted small"> · {e.city} · {formatDate(e.eventOn)}</span></li>
                  ))}
                </ul>
              </>
            )}
          </section>
        </aside>
      </div>
    </div>
  );
}
