import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ROLE_LABELS, api, type Me, type Role, type UserView } from '../lib/api';
import { formatDate } from '../lib/format';
import { ErrorNote } from './gtn';

const ROLES = Object.keys(ROLE_LABELS) as Role[];

export function UsersPage({ me }: { me: Me }) {
  const queryClient = useQueryClient();
  const users = useQuery({ queryKey: ['users'], queryFn: () => api.get<UserView[]>('/admin/users') });
  // Ticks are held here until Save; key = user id.
  const [drafts, setDrafts] = useState<Record<number, Role[]>>({});
  const [savedNote, setSavedNote] = useState('');
  const save = useMutation({
    mutationFn: async (changes: { id: number; roles: Role[] }[]) => {
      for (const c of changes) await api.put<UserView>(`/admin/users/${c.id}/roles`, c.roles);
    },
    onSuccess: async (_d, changes) => {
      await queryClient.invalidateQueries({ queryKey: ['users'] });
      setDrafts({});
      setSavedNote(changes.length === 1 ? 'Saved.' : `Saved changes for ${changes.length} people.`);
    },
  });

  const [adding, setAdding] = useState(false);
  const rolesOf = (u: UserView) => drafts[u.id] ?? u.roles;
  const sameRoles = (a: Role[], b: Role[]) => a.length === b.length && a.every((r) => b.includes(r));
  const changes = (users.data ?? [])
    .filter((u) => drafts[u.id] && !sameRoles(drafts[u.id], u.roles))
    .map((u) => ({ id: u.id, roles: drafts[u.id] }));
  const noRole = changes.some((c) => c.roles.length === 0);

  if (!me.roles.includes('ADMIN')) return <p>Only Admins can manage users.</p>;

  return (
    <>
      <div className="title-row">
        <h1>Users and roles</h1>
        {!adding && <button type="button" style={{ marginTop: 22 }} onClick={() => setAdding(true)}>Add user</button>}
      </div>
      <p className="lead">
        Add people here before they sign in, or they appear after their first Google sign-in. Tick the roles each person
        needs. Rates and contract values are visible only to Leadership, BD lead, Delivery and Admin.
      </p>
      {adding && <AddUser onDone={() => setAdding(false)} />}
      {save.error && <div className="notice bad">{save.error.message}</div>}
      <div className="actions" style={{ margin: '8px 0 12px' }}>
        <button type="button" disabled={changes.length === 0 || noRole || save.isPending}
          onClick={() => { setSavedNote(''); save.mutate(changes); }}>
          {save.isPending ? 'Saving…' : 'Save changes'}
        </button>
        <button type="button" className="secondary" disabled={changes.length === 0 || save.isPending}
          onClick={() => setDrafts({})}>Cancel</button>
        {changes.length > 0 && !noRole && (
          <span className="small muted">{changes.length === 1 ? 'Unsaved change for 1 person.' : `Unsaved changes for ${changes.length} people.`}</span>
        )}
        {noRole && <span className="small">Everyone needs at least one role.</span>}
        {changes.length === 0 && savedNote && <span className="small" role="status">{savedNote}</span>}
      </div>
      <div className="table-wrap">
        <table>
          <thead>
            <tr>
              <th>Person</th>
              {ROLES.map((r) => <th key={r}>{ROLE_LABELS[r]}</th>)}
              <th>Last sign-in</th>
            </tr>
          </thead>
          <tbody>
            {users.data?.map((u) => (
              <tr key={u.id} className={changes.some((c) => c.id === u.id) ? 'row-changed' : undefined}>
                <td>{u.name}<span className="sub">{u.email}</span></td>
                {ROLES.map((r) => (
                  <td key={r}>
                    <input
                      type="checkbox"
                      id={`role-${u.id}-${r}`}
                      aria-label={`${ROLE_LABELS[r]} for ${u.name}`}
                      checked={rolesOf(u).includes(r)}
                      disabled={save.isPending || (u.id === me.id && r === 'ADMIN')}
                      onChange={(e) => {
                        const cur = rolesOf(u);
                        const roles = e.target.checked ? [...cur, r] : cur.filter((x) => x !== r);
                        setSavedNote('');
                        setDrafts({ ...drafts, [u.id]: roles });
                      }}
                    />
                  </td>
                ))}
                <td>{u.lastLoginAt ? formatDate(u.lastLoginAt) : <span className="muted">Never</span>}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </>
  );
}

/** Add someone before their first sign-in: name, work email and roles. */
function AddUser({ onDone }: { onDone: () => void }) {
  const queryClient = useQueryClient();
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [roles, setRoles] = useState<Role[]>([]);
  const add = useMutation({
    mutationFn: () => api.post<UserView>('/admin/users', { name, email, roles }),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['users'] });
      onDone();
    },
  });
  return (
    <form className="form" aria-label="Add user" onSubmit={(e) => { e.preventDefault(); add.mutate(); }}>
      <h2>Add user</h2>
      <div className="grid">
        <label>Name<input value={name} onChange={(e) => setName(e.target.value)} required /></label>
        <label>Work email<input type="email" value={email} onChange={(e) => setEmail(e.target.value)} required
          placeholder="name@codewalnut.com" /></label>
      </div>
      <fieldset className="role-checks">
        <legend className="small muted">Roles</legend>
        {ROLES.map((r) => (
          <label key={r} className="check">
            <input type="checkbox" checked={roles.includes(r)}
              onChange={(e) => setRoles(e.target.checked ? [...roles, r] : roles.filter((x) => x !== r))} />
            {ROLE_LABELS[r]}
          </label>
        ))}
      </fieldset>
      <div className="actions">
        <button type="submit" disabled={add.isPending || roles.length === 0}>{add.isPending ? 'Adding…' : 'Add user'}</button>
        <button type="button" className="secondary" onClick={onDone}>Cancel</button>
        <span className="muted small">They sign in with their Google work account; their roles are ready.</span>
      </div>
      <ErrorNote error={add.error} />
    </form>
  );
}
