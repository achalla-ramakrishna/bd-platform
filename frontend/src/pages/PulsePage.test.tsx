import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router';
import { PulsePage, type PulseFeed } from './PulsePage';
import type { Me } from '../lib/api';

const me = { id: 1, email: 'sales.person@example-gcc.test', name: 'Sales Person', roles: ['ACCOUNT_EXECUTIVE'], canImport: false } as unknown as Me;

const feed: PulseFeed = {
  cities: ['Bengaluru', 'Hyderabad'], enabled: true, refreshesLeftToday: 3, lastSweepAt: '2026-12-10T00:45:00Z',
  items: [
    { id: 1, kind: 'NEW_CENTRE', title: 'Example Corp opens a second centre', summary: 'A new campus.', company: 'Example Corp',
      city: 'Bengaluru', happenedOn: '2026-12-09', url: 'https://news.example.test/1', sourceName: 'Example News',
      whyItMatters: 'Offer a pod for the new campus', origin: 'SWEEP', createdAt: '2026-12-10T00:46:00Z' },
    { id: 2, kind: 'EVENT', title: 'GCC Leaders Summit', company: 'GCC Leaders Summit', city: 'Hyderabad', eventOn: '2027-01-15',
      url: 'https://events.example.test/1', origin: 'SWEEP', createdAt: '2026-12-10T00:46:00Z' },
  ],
};

describe('GCC Pulse (ADR-0028)', () => {
  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it('shows news with why it matters, events apart, and offers to add a company as a lead', async () => {
    const fetchMock = vi.fn(async (url: string) => new Response(JSON.stringify(url.includes('/pulse/share') ? feed.items[0] : feed), { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(<QueryClientProvider client={client}><MemoryRouter><PulsePage me={me} /></MemoryRouter></QueryClientProvider>);
    expect(await screen.findByText('Example Corp opens a second centre')).toBeTruthy();
    expect(screen.getByText(/Offer a pod for the new campus/)).toBeTruthy();
    expect(screen.getByRole('link', { name: 'Add as a lead' }).getAttribute('href')).toContain('/leads/new?company=Example%20Corp&city=Bengaluru');
    expect(screen.getByRole('complementary', { name: 'Events' }).textContent).toContain('GCC Leaders Summit');
    // A non-lead doesn't hide items.
    expect(screen.queryByRole('button', { name: 'Hide' })).toBeNull();

    fireEvent.click(screen.getByRole('button', { name: 'Share news' }));
    fireEvent.change(screen.getByLabelText(/Paste the post or article/), { target: { value: 'A post about a new centre head.' } });
    fireEvent.click(screen.getByRole('button', { name: 'Add to Pulse' }));
    await waitFor(() => {
      const call = fetchMock.mock.calls.find(([u]) => String(u).endsWith('/pulse/share')) as unknown[] | undefined;
      expect(JSON.parse((call![1] as RequestInit).body as string).text).toBe('A post about a new centre head.');
    });
  });
});
