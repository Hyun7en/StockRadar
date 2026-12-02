import { Route, Routes } from 'react-router'
import Layout from './components/Layout'
import RequireLogin from './components/RequireLogin'
import HomePage from './pages/HomePage'
import LoginPage from './pages/LoginPage'
import LogoutPage from './pages/LogoutPage'
import NotFoundPage from './pages/NotFoundPage'
import ProductCategoryPage from './pages/ProductCategoryPage'
import ProductModelPage from './pages/ProductModelPage'
import SignupPage from './pages/SignupPage'
import WishlistPage from './pages/WishlistPage'

export default function App() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route index element={<HomePage />} />
        <Route path="products" element={<ProductCategoryPage />} />
        <Route path="products/:slug" element={<ProductModelPage />} />
        <Route path="login" element={<LoginPage />} />
        <Route path="signup" element={<SignupPage />} />
        <Route path="logout" element={<LogoutPage />} />
        <Route element={<RequireLogin />}>
          <Route path="wishlist" element={<WishlistPage />} />
        </Route>
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  )
}
