import { Route, Routes } from 'react-router'
import AdminLayout from './components/AdminLayout'
import Layout from './components/Layout'
import MyPageLayout from './components/MyPageLayout'
import RequireLogin, { WaitForMe } from './components/RequireLogin'
import AboutPage from './pages/AboutPage'
import AdminInquiriesPage from './pages/AdminInquiriesPage'
import AdminNewsPage from './pages/AdminNewsPage'
import AdminReportsPage from './pages/AdminReportsPage'
import AiPickerPage from './pages/AiPickerPage'
import BoardDetailPage from './pages/BoardDetailPage'
import { BoardEditPage, BoardWritePage } from './pages/BoardFormPage'
import BoardListPage from './pages/BoardListPage'
import ComparePage from './pages/ComparePage'
import FindIdPage from './pages/FindIdPage'
import HomePage from './pages/HomePage'
import InquiryFormPage from './pages/InquiryFormPage'
import InquiryPage from './pages/InquiryPage'
import LoginPage from './pages/LoginPage'
import LogoutPage from './pages/LogoutPage'
import MyInquiriesPage from './pages/MyInquiriesPage'
import { MyCommentsPage, MyPostsPage } from './pages/MyPostsPages'
import NewsPage from './pages/NewsPage'
import NotFoundPage from './pages/NotFoundPage'
import PasswordResetPage from './pages/PasswordResetPage'
import PrivacyPage from './pages/PrivacyPage'
import ProductDetailPage from './pages/ProductDetailPage'
import ProductModelPage from './pages/ProductModelPage'
import ProfilePage from './pages/ProfilePage'
import RejoinBlockedPage from './pages/RejoinBlockedPage'
import SignupPage from './pages/SignupPage'
import SocialSignupPage from './pages/SocialSignupPage'
import TermsPage from './pages/TermsPage'
import WishlistPage from './pages/WishlistPage'
import WithdrawPage from './pages/WithdrawPage'

export default function App() {
  return (
    <Routes>
      <Route element={<Layout />}>
        <Route index element={<HomePage />} />
        <Route path="products" element={<ProductModelPage />} />
        <Route path="products/:slug" element={<ProductModelPage />} />
        <Route path="product-stores/:productStoreId" element={<ProductDetailPage />} />
        <Route path="compare" element={<ComparePage />} />
        <Route path="ai" element={<AiPickerPage />} />
        <Route path="news" element={<NewsPage />} />
        <Route path="boards" element={<BoardListPage />} />
        <Route path="boards/:boardId" element={<BoardDetailPage />} />
        <Route path="login" element={<LoginPage />} />
        <Route path="signup" element={<SignupPage />} />
        <Route path="signup/social" element={<SocialSignupPage />} />
        <Route path="signup/blocked" element={<RejoinBlockedPage />} />
        <Route path="logout" element={<LogoutPage />} />
        <Route path="find-id" element={<FindIdPage />} />
        <Route path="password-reset" element={<PasswordResetPage />} />
        <Route path="about" element={<AboutPage />} />
        <Route path="terms" element={<TermsPage />} />
        <Route path="privacy" element={<PrivacyPage />} />
        <Route path="inquiry" element={<InquiryPage />} />
        <Route element={<WaitForMe />}>
          <Route path="boards/new" element={<BoardWritePage />} />
          <Route path="boards/:boardId/edit" element={<BoardEditPage />} />
        </Route>
        <Route element={<RequireLogin />}>
          <Route element={<MyPageLayout />}>
            <Route path="wishlist" element={<WishlistPage />} />
            <Route path="profile" element={<ProfilePage />} />
            <Route path="profile/posts" element={<MyPostsPage />} />
            <Route path="profile/comments" element={<MyCommentsPage />} />
            <Route path="profile/inquiries" element={<MyInquiriesPage />} />
          </Route>
          <Route path="profile/withdraw" element={<WithdrawPage />} />
          <Route path="inquiry/new" element={<InquiryFormPage />} />
        </Route>
        <Route element={<RequireLogin admin />}>
          <Route element={<AdminLayout />}>
            <Route path="admin/inquiries/:inquiryId?" element={<AdminInquiriesPage />} />
            <Route path="admin/reports/:kind?/:id?" element={<AdminReportsPage />} />
            <Route path="admin/news" element={<AdminNewsPage />} />
          </Route>
        </Route>
        <Route path="*" element={<NotFoundPage />} />
      </Route>
    </Routes>
  )
}
