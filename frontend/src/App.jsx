import { Navigate, Route, Routes } from 'react-router-dom'
import EvaluationDashboard from './components/dashboard/EvaluationDashboard'
import OverviewDashboard from './components/dashboard/OverviewDashboard'
import RepoDashboard from './components/dashboard/RepoDashboard'
import SettingsDashboard from './components/dashboard/SettingsDashboard'
import AuthCallbackPage from './pages/AuthCallbackPage'
import ChatPage from './pages/ChatPage'
import DashboardPage from './pages/DashboardPage'
import LandingPage from './pages/LandingPage'
import LoginPage from './pages/LoginPage'

function App() {
  return (
    <Routes>
      <Route path="/" element={<LandingPage />} />
      <Route path="/login" element={<LoginPage />} />
      <Route path="/auth/callback" element={<AuthCallbackPage />} />

      <Route path="/dashboard" element={<DashboardPage />}>
        <Route index element={<RepoDashboard />} />
        <Route path="overview" element={<OverviewDashboard />} />
        <Route path="settings" element={<SettingsDashboard />} />
        <Route path="repos/:repoId/evaluation" element={<EvaluationDashboard />} />
      </Route>

      <Route path="/chat/:repoId" element={<ChatPage />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}

export default App