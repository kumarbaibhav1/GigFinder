import { useEffect, useState } from 'react'
import axios from 'axios'

interface UserRow { id: number; name: string; email?: string; phone: string; role: string; banned?: boolean }

export default function Users() {
  const [users, setUsers] = useState<UserRow[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const load = async () => {
    try {
      const token = localStorage.getItem('adminToken')
      if (token) axios.defaults.headers.common['Authorization'] = `Bearer ${token}`
      const res = await axios.get('/api/admin/users')
      setUsers(res.data)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [])

  const setBanned = async (u: UserRow, banned: boolean) => {
    if (banned && !window.confirm(`Ban ${u.name}? They will be signed out and can't log in until unbanned.`)) return
    setError('')
    try {
      await axios.post(`/api/admin/users/${u.id}/${banned ? 'ban' : 'unban'}`)
      await load()
    } catch (e: any) {
      const data = e?.response?.data
      setError((typeof data === 'string' ? data : data?.error) || 'Could not update the user.')
    }
  }

  if (loading) return <div className="p-6">Loading users...</div>

  return (
    <div className="max-w-7xl mx-auto py-6 sm:px-6 lg:px-8">
      <h1 className="text-2xl font-bold mb-6">Users</h1>
      {error && <p className="text-sm text-red-600 mb-4">{error}</p>}
      <div className="bg-white rounded-xl shadow border">
        <table className="w-full text-sm">
          <thead>
            <tr className="bg-gray-50 text-left">
              <th className="p-3">ID</th>
              <th className="p-3">Name</th>
              <th className="p-3">Phone</th>
              <th className="p-3">Email</th>
              <th className="p-3">Role</th>
              <th className="p-3">Status</th>
              <th className="p-3">Actions</th>
            </tr>
          </thead>
          <tbody>
            {users.map(u => (
              <tr key={u.id} className="border-t">
                <td className="p-3">{u.id}</td>
                <td className="p-3">{u.name}</td>
                <td className="p-3">{u.phone}</td>
                <td className="p-3">{u.email || '-'}</td>
                <td className="p-3">{u.role}</td>
                <td className="p-3">
                  {u.banned
                    ? <span className="px-2 py-0.5 rounded-full bg-red-100 text-red-700">Banned</span>
                    : <span className="px-2 py-0.5 rounded-full bg-green-100 text-green-700">Active</span>}
                </td>
                <td className="p-3">
                  {u.role === 'ADMIN' ? (
                    <span className="text-gray-400">-</span>
                  ) : u.banned ? (
                    <button onClick={() => setBanned(u, false)} className="px-3 py-1 bg-green-600 text-white rounded">Unban</button>
                  ) : (
                    <button onClick={() => setBanned(u, true)} className="px-3 py-1 bg-red-600 text-white rounded">Ban</button>
                  )}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  )
}
