import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ROLE_LABELS, api, type Me, type Role, type UserView } from '../lib/api';
import { formatDate } from '../lib/format';
import { ErrorNote } from './gtn';

const ROLES = Object.keys(ROLE_LABELS) as Role[];

export function UsersPage({ me }: { me: Me }) {
  const queryClient = useQueryClient();
  const users = useQuery({ queryKey: ['users'], queryFn: () => api.get<UserView[]>('/admin/users') });
  const save = useMutation({
    mutationFn: ({ id, roles }: { id: number; roles: Role[] }) => api.put<UserView>(`/admin/users/${id}/roles`, roles),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: ['users'] }),
  });

  const [adding, setAdding] = useState(false);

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
              <tr key={u.id}>
                <td>{u.name}<span className="sub">{u.email}</span></td>
                {ROLES.map((r) => (
                  <td key={r}>
                    <input
                      type="checkbox"
                      id={`role-${u.id}-${r}`}
                      aria-label={`${ROLE_LABELS[r]} for ${u.name}`}
                      checked={u.roles.includes(r)}
                      disabled={save.isPending || (u.id === me.id && r === 'ADMIN')}
                      onChange={(e) => {
                        const roles = e.target.checked ? [...u.roles, r] : u.roles.filter((x) => x !== r);
                        save.mutate({ id: u.id, roles });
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
