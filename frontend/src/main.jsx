import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router-dom'
import './index.css'
import App from './App.jsx'
import AppToaster from './components/AppToaster.jsx'
import { ThemeProvider } from './provider/ThemeProvider.jsx'
import { QueryProvider } from './provider/QueryProvider.jsx'

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <ThemeProvider>
      <QueryProvider>
        <BrowserRouter>
          <App />
          <AppToaster />
        </BrowserRouter>
      </QueryProvider>
    </ThemeProvider>
  </StrictMode>,
)