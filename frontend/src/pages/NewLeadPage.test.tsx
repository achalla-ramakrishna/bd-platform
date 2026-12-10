import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { MemoryRouter } from 'react-router';
import { NewLeadPage } from './NewLeadPage';
import type { Me } from '../lib/api';

const me = { id: 1, email: 'admin@example-gcc.test', name: 'Admin Person', roles: ['BD_LEAD'], canImport: false } as unknown as Me;

const match = {
  accounts: [{
    id: 3, name: 'Example GCC Bengaluru', parentCompany: 'Example Corp', city: 'Bengaluru', websiteDomain: 'example-gcc.test',
    openOpportunities: [{ id: 9, name: 'Java team', stageLabel: 'Qualified', ownerName: 'Admin Person' }],
    contacts: [{ id: 5, accountId: 3, fullName: 'Person One', title: 'Director' }],
  }],
};

describe('New lead (ADR-0027)', () => {
  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it('shows what BeeDi already has and attaches the lead to the chosen opportunity', async () => {
    const fetchMock = vi.fn(async (url: string, _init?: RequestInit) => new Response(JSON.stringify(url.includes('/leads/match') ? match
      : { accountId: 3, accountCreated: false, contactId: 5, contactCreated: false, opportunityId: 9, opportunityCreated: false, conversationId: 12 }),
    { status: url.includes('/leads/match') ? 200 : 201 }));
    vi.stubGlobal('fetch', fetchMock);
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(<QueryClientProvider client={client}><MemoryRouter><NewLeadPage me={me} /></MemoryRouter></QueryClientProvider>);

    fireEvent.change(screen.getByLabelText('Company name'), { target: { value: 'Example' } });
    fireEvent.click(await screen.findByRole('radio', { name: /Example GCC Bengaluru/ }, { timeout: 2000 }));
    fireEvent.click(await screen.findByRole('radio', { name: /Person One/ }));
    fireEvent.click(screen.getByRole('radio', { name: /Attach to Java team/ }));
    fireEvent.change(screen.getByLabelText('Lead source'), { target: { value: 'INBOUND' } });
    fireEvent.change(screen.getByLabelText('Their message, or what was said'), { target: { value: 'We need a QA engineer.' } });
    fireEvent.click(screen.getByRole('button', { name: 'Add the lead' }));

    expect(await screen.findByText(/attached to the open opportunity/)).toBeTruthy();
    const call = fetchMock.mock.calls.find(([u, init]) => String(u).endsWith('/leads') && init?.method === 'POST');
    const body = JSON.parse(call![1]!.body as string);
    expect(body).toMatchObject({ accountId: 3, newAccount: null, contactId: 5, newContact: null, opportunityId: 9, source: 'INBOUND',
      message: 'We need a QA engineer.' });
  });
});
