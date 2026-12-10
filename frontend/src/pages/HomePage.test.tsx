import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router';
import { HomePage, shortInr, type Dashboard } from './HomePage';
import type { Me } from '../lib/api';

const me = { id: 1, email: 'admin@example-gcc.test', name: 'Admin Person', roles: ['ADMIN'], canImport: true } as unknown as Me;

const dashboard: Dashboard = {
  scope: 'TEAM', canSeeTeam: true, name: 'Admin Person', day: '2026-12-10',
  kpis: [
    { key: 'PIPELINE', label: 'Open pipeline', value: 2, amountInr: 2550000, link: '/pipeline' },
    { key: 'TOUCHES', label: 'Touches, 7 days', value: 12, previous: 8, link: '/conversations' },
  ],
  waiting: { replies: 2, overdueSteps: 0, gtnDue: 1, queueToday: 5, callsThisWeek: 1 },
  activity: Array.from({ length: 14 }, (_, i) => ({ day: `2026-11-${String(27 + i > 30 ? 27 + i - 30 : 27 + i).padStart(2, '0')}`, touches: i % 3 })),
  streak: 4,
  funnel: [{ code: 'LEAD', label: 'Lead', count: 1, valueInr: 1000000 }],
  sources: [{ source: 'INBOUND', leads: 1, won: 0 }],
  atRisk: [{ id: 7, name: 'Quiet data deal', accountName: 'Example GCC', stageLabel: 'Proposal', valueInr: 5000000, ownerName: 'Admin Person', idleDays: 20 }],
  brief: {
    headline: 'A strong week: replies are up.',
    insights: [{ kind: 'WIN', text: '12 touches against 8.' }, { kind: 'RISK', text: 'One deal is going quiet.' }],
    moves: [{ text: 'Answer the 2 replies waiting', link: '/replies' }, { text: 'Wake up Quiet data deal', link: '/opportunities/7' }],
  },
  briefSource: 'AI', refreshesLeft: 4,
  pulse: [{ id: 1, kind: 'NEW_CENTRE', title: 'Example Corp opens a second centre', city: 'Bengaluru', origin: 'SWEEP', createdAt: '2026-12-10T00:46:00Z' }],
  events: [],
};

describe('Home (ADR-0029)', () => {
  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it('writes rupees the Indian way', () => {
    expect(shortInr(2550000)).toBe('₹26 L');
    expect(shortInr(150000)).toBe('₹1.5 L');
    expect(shortInr(32000000)).toBe('₹3.2 Cr');
  });

  it('leads with the AI read and today\'s moves, then the numbers, and switches between team and mine', async () => {
    const fetchMock = vi.fn(async (url: string) => new Response(JSON.stringify(url.includes('scope=MINE') ? { ...dashboard, scope: 'MINE' } : dashboard),
      { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(<QueryClientProvider client={client}><MemoryRouter><HomePage me={me} /></MemoryRouter></QueryClientProvider>);
    expect(await screen.findByText('A strong week: replies are up.')).toBeTruthy();
    expect(screen.getByRole('link', { name: /Answer the 2 replies waiting/ }).getAttribute('href')).toBe('/replies');
    expect(screen.getByText('₹26 L')).toBeTruthy();
    expect(screen.getByText('▲ 4 vs last week')).toBeTruthy();
    expect(screen.getByText(/4-day streak/)).toBeTruthy();
    expect(screen.getByText('20 days quiet')).toBeTruthy();
    expect(screen.getByText('Example Corp opens a second centre')).toBeTruthy();
    fireEvent.click(screen.getByRole('button', { name: 'Mine' }));
    await waitFor(() => expect(fetchMock.mock.calls.some(([u]) => String(u).endsWith('/home?scope=MINE'))).toBe(true));
  });
});
