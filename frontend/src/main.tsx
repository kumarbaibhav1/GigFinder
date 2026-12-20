import React from 'react'
import ReactDOM from 'react-dom/client'
import { createBrowserRouter, RouterProvider } from 'react-router-dom'
import './index.css'
import RootLayout from './pages/RootLayout'
import { AuthProvider } from './lib/auth'
import { ThemeProvider } from './lib/theme'
import { ToastProvider } from './hooks/useToast'
import { I18nProvider } from './lib/i18n'
import Landing from './pages/Landing'
import Login from './pages/auth/Login'
import Register from './pages/auth/Register'
import ClientDashboard from './pages/client/ClientDashboard'
import WorkerDashboard from './pages/worker/WorkerDashboard'
import Profile from './pages/Profile'
import Services from './pages/Services'
import ServiceDetail from './pages/ServiceDetail'
import About from './pages/About'
import Contact from './pages/Contact'
import AdminDashboard from './components/AdminDashboard'
import ProtectedRoute from './components/ProtectedRoute'

const router = createBrowserRouter([
  {
    path: '/',
    element: <RootLayout />,
    children: [
      { index: true, element: <Landing /> },
      { path: 'login', element: <Login /> },
      { path: 'register', element: <Register /> },
      { path: 'client', element: (
        <ProtectedRoute allow={['CLIENT','ADMIN']}>
          <ClientDashboard />
        </ProtectedRoute>
      ) },
      { path: 'worker', element: (
        <ProtectedRoute allow={['WORKER','ADMIN']}>
          <WorkerDashboard />
        </ProtectedRoute>
      ) },
      { path: 'profile', element: (
        <ProtectedRoute allow={['CLIENT','WORKER','ADMIN']}>
          <Profile />
        </ProtectedRoute>
      ) },
      { path: 'services', element: <Services /> },
      { path: 'service/:id', element: <ServiceDetail /> },
      { path: 'about', element: <About /> },
      { path: 'contact', element: <Contact /> },
      { path: 'admin', element: (
        <ProtectedRoute allow={['ADMIN']}>
          <AdminDashboard />
        </ProtectedRoute>
      ) },
    ]
  }
])

ReactDOM.createRoot(document.getElementById('root')!).render(
  <React.StrictMode>
    <ThemeProvider>
      <I18nProvider>
        <ToastProvider>
          <AuthProvider>
            <RouterProvider router={router} />
          </AuthProvider>
        </ToastProvider>
      </I18nProvider>
    </ThemeProvider>
  </React.StrictMode>
)


