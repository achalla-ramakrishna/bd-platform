import { useEffect, useState } from 'react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { Link, useSearchParams } from 'react-router';
import { api, canEditPipeline, LEAD_SOURCE_LABELS, type AssistantAnswer, type LeadSource, type Me } from '../lib/api';
import { ErrorNote } from './gtn';

/** New lead (ADR-0027): from a lead to an account, person, opportunity and conversation, reusing what we have. */
interface Person { id: number; accountId: number; fullName: string; title?: string | null; email?: string | null }
interface OpportunityRef { id: number; name: string; stageLabel: string; ownerName: string }
interface AccountMatch {
  id: number; name: string; parentCompany: string; city: string; websiteDomain: string;
  openOpportunities: OpportunityRef[]; contacts: Person[];
}
interface Created {
  accountId: number; accountCreated: boolean; contactId: number; contactCreated: boolean; opportunityId: number;
  opportunityCreated: boolean; conversationId: number;
}

const CHANNELS: Record<string, string> = {
  EMAIL: 'Email', LINKEDIN_MESSAGE: 'LinkedIn message', CALL: 'Phone call', MEETING: 'Meeting', EVENT: 'At an event', REFERRAL: 'Referral',
};

/** Waits until typing pauses, so matching doesn't run on every key. */
function useDebounced<T>(value: T, ms = 350): T {
  const [v, setV] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setV(value), ms);
    return () => clearTimeout(t);
  }, [value, ms]);
  return v;
}

export function NewLeadPage({ me }: { me: Me }) {
  const [params] = useSearchParams();
  const [paste, setPaste] = useState('');
  const [company, setCompany] = useState(params.get('company') ?? '');
  const [parentCompany, setParentCompany] = useState('');
  const [domain, setDomain] = useState('');
  const [city, setCity] = useState(params.get('city') ?? '');
  const [industry, setIndustry] = useState('');
  const [person, setPerson] = useState('');
  const [title, setTitle] = useState('');
  const [email, setEmail] = useState('');
  const [linkedin, setLinkedin] = useState('');
  const [oppName, setOppName] = useState('');
  const [oppType, setOppType] = useState('STAFF_AUGMENTATION');
  const [need, setNeed] = useState('');
  const [source, setSource] = useState<LeadSource | ''>('');
  const [sourceDetail, setSourceDetail] = useState(params.get('detail') ?? '');
  const [channel, setChannel] = useState('EMAIL');
  const [message, setMessage] = useState('');
  // Choices among what BeeDi already has; null means "new".
  const [accountId, setAccountId] = useState<number | null>(null);
  const [contactId, setContactId] = useState<number | null>(null);
  const [opportunityId, setOpportunityId] = useState<number | null>(null);

  const q = useDebounced({ company, domain, person });
  const match = useQuery({
    queryKey: ['leads', 'match', q],
    queryFn: () => api.get<{ accounts: AccountMatch[] }>(`/leads/match?company=${encodeURIComponent(q.company)}`
      + `&domain=${encodeURIComponent(q.domain)}&person=${encodeURIComponent(q.person)}`),
    enabled: (q.company.trim().length >= 2 || q.domain.trim().length >= 3),
  });
  const matches = match.data?.accounts ?? [];
  const chosen = matches.find((a) => a.id === accountId) ?? null;

  // Picking another account clears choices that belonged to the last one.
  useEffect(() => {
    if (accountId != null && !matches.some((a) => a.id === accountId)) setAccountId(null);
  }, [matches, accountId]);
  useEffect(() => {
    setContactId(null);
    setOpportunityId(null);
  }, [accountId]);

  const fill = useMutation({
    mutationFn: () => {
      const form = new FormData();
      form.append('text', paste);
      return api.postForm<AssistantAnswer>('/assistant/read', form);
    },
    onSuccess: (a) => {
      const r = a.reading;
      const acc = r.account;
      if (acc?.name || r.company) setCompany(acc?.name || r.company);
      if (acc?.parentCompany) setParentCompany(acc.parentCompany);
      if (acc?.websiteDomain) setDomain(acc.websiteDomain);
      if (acc?.city || r.city) setCity(acc?.city || r.city);
      if (acc?.industry) setIndustry(acc.industry);
      if (r.fullName) setPerson(r.fullName);
      if (r.title) setTitle(r.title);
      if (r.linkedinUrl) setLinkedin(r.linkedinUrl);
      const emailInText = paste.match(/[\w.+-]+@[\w-]+\.[\w.-]+/);
      if (emailInText) setEmail(emailInText[0]);
      if (r.opportunity?.name) setOppName(r.opportunity.name);
      if (r.opportunity?.type) setOppType(r.opportunity.type);
      if (r.opportunity?.needSummary) setNeed(r.opportunity.needSummary);
      if (!message) setMessage(paste.slice(0, 2000));
      if (r.channel && CHANNELS[r.channel]) setChannel(r.channel);
    },
  });

  const create = useMutation({
    mutationFn: () => api.post<Created>('/leads', {
      accountId,
      newAccount: accountId == null ? { name: company, parentCompany, city, websiteDomain: domain, industry } : null,
      contactId,
      newContact: contactId == null ? { fullName: person, title, email: email || null, linkedinUrl: linkedin || null } : null,
      opportunityId,
      opportunityName: opportunityId == null ? oppName : null,
      opportunityType: oppType,
      need,
      source,
      sourceDetail,
      channel,
      message,
    }),
  });

  if (!canEditPipeline(me)) return <p className="muted">Adding leads is for people who work the pipeline.</p>;

  if (create.data) {
    const c = create.data;
    return (
      <>
        <h1>Lead added</h1>
        <div className="notice good" role="status">
          {c.opportunityCreated ? 'A new opportunity is in the pipeline at Lead stage' : 'The lead is attached to the open opportunity'}
          {c.accountCreated ? ', with a new account' : ''}{c.contactCreated ? ' and a new contact' : ''}. Next step: reply to them by tomorrow.
        </div>
        <div className="actions">
          <Link className="button" to={`/opportunities/${c.opportunityId}`}>Open the opportunity</Link>
          <Link className="button secondary" to={`/conversations/${c.conversationId}`}>Open the conversation</Link>
          <Link className="button secondary" to={`/accounts/${c.accountId}`}>Open the account</Link>
          <button type="button" className="secondary" onClick={() => window.location.reload()}>Add another lead</button>
        </div>
      </>
    );
  }

  return (
    <>
      <h1>New lead</h1>
      <p className="lead">From a lead to the pipeline in a minute. Paste the email or message and BeeDi fills the form; it shows what we
        already have for the company, so you can attach the lead to an open opportunity instead of starting a new one.</p>

      <section className="form" aria-label="Paste the lead">
        <label className="wide">Paste the email or message (optional)
          <textarea rows={4} value={paste} onChange={(e) => setPaste(e.target.value)}
            placeholder="Paste the lead's email, LinkedIn message or your notes from the call" />
        </label>
        <div className="actions">
          <button type="button" className="secondary" disabled={!paste.trim() || fill.isPending} onClick={() => fill.mutate()}>
            {fill.isPending ? 'Reading…' : 'Fill the form from this'}</button>
          {fill.isSuccess && <span className="muted small" role="status">Filled in. Check each field.</span>}
        </div>
        <ErrorNote error={fill.error} />
      </section>

      <form className="form" aria-label="New lead" onSubmit={(e) => { e.preventDefault(); create.mutate(); }}>
        <h2>Company</h2>
        <div className="grid">
          <label>Company name<input value={company} onChange={(e) => setCompany(e.target.value)} required={accountId == null} /></label>
          <label>Website domain<input value={domain} onChange={(e) => setDomain(e.target.value)} placeholder="example.com" /></label>
          <label>City (the centre the lead is for)<input value={city} onChange={(e) => setCity(e.target.value)} /></label>
          {accountId == null && (
            <>
              <label>Parent company<input value={parentCompany} onChange={(e) => setParentCompany(e.target.value)} placeholder="Same as the company" /></label>
              <label>Industry<input value={industry} onChange={(e) => setIndustry(e.target.value)} /></label>
            </>
          )}
        </div>
        {matches.length > 0 && (
          <div className="lead-match" aria-label="Already in BeeDi">
            <div className="label">Already in BeeDi</div>
            {matches.map((a) => (
              <label key={a.id} className="check">
                <input type="radio" name="account" checked={accountId === a.id} onChange={() => setAccountId(a.id)} />
                <span><strong>{a.name}</strong> <span className="muted small">{a.parentCompany} · {a.city} · {a.websiteDomain}
                  {a.openOpportunities.length > 0 && ` · ${a.openOpportunities.length} open opportunit${a.openOpportunities.length === 1 ? 'y' : 'ies'}`}</span></span>
              </label>
            ))}
            <label className="check">
              <input type="radio" name="account" checked={accountId == null} onChange={() => setAccountId(null)} />
              <span>None of these: add <strong>{company || 'the company'}</strong> as a new account</span>
            </label>
          </div>
        )}

        <h2>Person</h2>
        {chosen && chosen.contacts.length > 0 && (
          <div className="lead-match">
            {chosen.contacts.map((c) => (
              <label key={c.id} className="check">
                <input type="radio" name="contact" checked={contactId === c.id} onChange={() => setContactId(c.id)} />
                <span><strong>{c.fullName}</strong> <span className="muted small">{[c.title, c.email].filter(Boolean).join(' · ')}</span></span>
              </label>
            ))}
            <label className="check">
              <input type="radio" name="contact" checked={contactId == null} onChange={() => setContactId(null)} />
              <span>Someone new</span>
            </label>
          </div>
        )}
        {contactId == null && (
          <div className="grid">
            <label>Full name<input value={person} onChange={(e) => setPerson(e.target.value)} required /></label>
            <label>Title<input value={title} onChange={(e) => setTitle(e.target.value)} /></label>
            <label>Email<input type="email" value={email} onChange={(e) => setEmail(e.target.value)} /></label>
            <label>LinkedIn profile<input value={linkedin} onChange={(e) => setLinkedin(e.target.value)} placeholder="https://www.linkedin.com/in/…" /></label>
          </div>
        )}

        <h2>Opportunity</h2>
        {chosen && chosen.openOpportunities.length > 0 && (
          <div className="lead-match">
            {chosen.openOpportunities.map((o) => (
              <label key={o.id} className="check">
                <input type="radio" name="opportunity" checked={opportunityId === o.id} onChange={() => setOpportunityId(o.id)} />
                <span>Attach to <strong>{o.name}</strong> <span className="muted small">{o.stageLabel} · {o.ownerName}</span></span>
              </label>
            ))}
            <label className="check">
              <input type="radio" name="opportunity" checked={opportunityId == null} onChange={() => setOpportunityId(null)} />
              <span>A new opportunity</span>
            </label>
          </div>
        )}
        {opportunityId == null && (
          <div className="grid">
            <label>Name<input value={oppName} onChange={(e) => setOppName(e.target.value)} required
              placeholder="For example: React team for the store platform" /></label>
            <label>Type
              <select value={oppType} onChange={(e) => setOppType(e.target.value)}>
                <option value="STAFF_AUGMENTATION">Staff augmentation</option>
                <option value="PROJECT">Project</option>
              </select>
            </label>
          </div>
        )}
        <label className="wide">What they need<textarea rows={2} value={need} onChange={(e) => setNeed(e.target.value)} /></label>

        <h2>Where it came from</h2>
        <div className="grid">
          <label>Lead source
            <select value={source} onChange={(e) => setSource(e.target.value as LeadSource)} required>
              <option value="">Choose…</option>
              {(Object.keys(LEAD_SOURCE_LABELS) as LeadSource[]).map((s) => <option key={s} value={s}>{LEAD_SOURCE_LABELS[s]}</option>)}
            </select>
          </label>
          <label>Detail<input value={sourceDetail} onChange={(e) => setSourceDetail(e.target.value)}
            placeholder="Who referred them, which event, which campaign" /></label>
          <label>How it reached us
            <select value={channel} onChange={(e) => setChannel(e.target.value)}>
              {Object.entries(CHANNELS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
            </select>
          </label>
        </div>
        <label className="wide">Their message, or what was said<textarea rows={4} value={message} onChange={(e) => setMessage(e.target.value)} required /></label>

        <div className="actions">
          <button type="submit" disabled={create.isPending}>{create.isPending ? 'Adding…' : 'Add the lead'}</button>
          <span className="muted small">Creates only what's new, and sets "reply to the lead" for tomorrow.</span>
        </div>
        <ErrorNote error={create.error} />
      </form>
    </>
  );
}
