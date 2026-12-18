import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { UsersPage } from './UsersPage';
import type { Me } from '../lib/api';

const me = { id: 1, email: 'admin@example-gcc.test', name: 'Admin Person', roles: ['ADMIN'], canImport: true } as unknown as Me;

describe('Users: add someone before they sign in', () => {
  afterEach(() => {
    cleanup();
    vi.unstubAllGlobals();
  });

  it('sends the name, email and ticked roles', async () => {
    const fetchMock = vi.fn(async (_url: string, init?: RequestInit) => new Response(JSON.stringify(init?.method === 'POST'
      ? { id: 2, email: 'new.person@example-gcc.test', name: 'New Person', active: true, roles: ['ADMIN'] } : []), { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(<QueryClientProvider client={client}><UsersPage me={me} /></QueryClientProvider>);
    fireEvent.click(await screen.findByRole('button', { name: 'Add user' }));
    fireEvent.change(screen.getByLabelText('Name'), { target: { value: 'New Person' } });
    fireEvent.change(screen.getByLabelText('Work email'), { target: { value: 'new.person@example-gcc.test' } });
    fireEvent.click(screen.getByRole('checkbox', { name: 'Admin' }));
    fireEvent.click(screen.getAllByRole('button', { name: 'Add user' }).at(-1)!);
    await waitFor(() => {
      const call = fetchMock.mock.calls.find(([, init]) => init?.method === 'POST');
      expect(JSON.parse(call![1]!.body as string)).toEqual({ name: 'New Person', email: 'new.person@example-gcc.test', roles: ['ADMIN'] });
    });
  });

  it('holds role ticks until Save changes', async () => {
    const list = [{ id: 7, email: 'engineer.a@example-gcc.test', name: 'Engineer A', active: true, roles: ['DELIVERY'] }];
    const fetchMock = vi.fn(async (_url: string, init?: RequestInit) => new Response(JSON.stringify(init?.method === 'PUT' ? list[0] : list), { status: 200 }));
    vi.stubGlobal('fetch', fetchMock);
    const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
    render(<QueryClientProvider client={client}><UsersPage me={me} /></QueryClientProvider>);
    fireEvent.click(await screen.findByRole('checkbox', { name: 'BD lead for Engineer A' }));
    expect(fetchMock.mock.calls.some(([, init]) => init?.method === 'PUT')).toBe(false);
    fireEvent.click(screen.getByRole('button', { name: 'Save changes' }));
    await waitFor(() => {
      const call = fetchMock.mock.calls.find(([, init]) => init?.method === 'PUT');
      expect(call![0]).toContain('/admin/users/7/roles');
      expect(JSON.parse(call![1]!.body as string)).toEqual(['DELIVERY', 'BD_LEAD']);
    });
    expect((await screen.findByRole('status')).textContent).toBe('Saved.');
  });
});
