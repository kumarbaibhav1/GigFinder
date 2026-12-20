/** Where each kind of user works: customers post jobs, workers take them, admins run the site. */
export function dashboardPath(role?: string): string {
  if (role === 'ADMIN') return '/admin'
  if (role === 'WORKER') return '/worker'
  return '/client'
}
