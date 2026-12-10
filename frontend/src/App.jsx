import { useCallback, useEffect, useRef, useState } from "react";
import { useTranslation } from "react-i18next";
import Header from "./components/Header.jsx";
import AppLink, {
  catalogHref,
  completedRemindersHref,
  confirmEmailHref,
  cropSheetPath,
  gardensHref,
  homeHref,
  loginHref,
  navigateTo,
  privacyHref,
  profileHref,
  registerHref,
  seedBankHref,
  seedbedHref,
  usePathname,
} from "./components/AppLink.jsx";
import CatalogPage from "./components/CatalogPage.jsx";
import CompletedRemindersPage from "./components/CompletedRemindersPage.jsx";
import ConfirmEmailPage from "./components/ConfirmEmailPage.jsx";
import LandingPage from "./components/LandingPage.jsx";
import LoginForm from "./components/LoginForm.jsx";
import PrivacyPage from "./components/PrivacyPage.jsx";
import ProfilePage from "./components/ProfilePage.jsx";
import RegisterForm from "./components/RegisterForm.jsx";
import SignedInContent from "./components/SignedInContent.jsx";
import { apiRequest, readSession, storeSession } from "./lib/api.js";

const pages = {
  [seedBankHref]: "bank",
  [seedbedHref]: "seedbed",
  [gardensHref]: "gardens",
  [completedRemindersHref]: "completedReminders",
};
const pageTitles = {
  bank: "seeds.heading",
  seedbed: "seedbed.heading",
  gardens: "garden.overview",
  completedReminders: "reminders.historyHeading",
};

export default function App() {
  const { t } = useTranslation();
  const [session, setSession] = useState(readSession);
  const activeSession = useRef(session);
  const [expired, setExpired] = useState(false);
  const [authNotice, setAuthNotice] = useState(null);
  const pathname = usePathname();
  const page = pages[pathname];
  const showLogin = pathname === loginHref;
  const showRegistration = pathname === registerHref;
  const showPrivacy = pathname === privacyHref;
  const showProfile = pathname === profileHref;
  const showEmailConfirmation = pathname === confirmEmailHref;
  const showCatalog =
    pathname === catalogHref || pathname.startsWith(`${catalogHref}/`);
  const catalogId = pathname.slice(catalogHref.length + 1);
  const sheetId = pathname.startsWith(cropSheetPath)
    ? pathname.slice(cropSheetPath.length)
    : "";
  const showSheet = /^[1-9]\d*$/.test(sheetId);
  const showHome = pathname === homeHref.replace(/\/$/, "");
  const protectedPage = showProfile || Boolean(page) || showSheet;
  const unknownPage =
    !showHome &&
    !showLogin &&
    !showRegistration &&
    !showPrivacy &&
    !showCatalog &&
    !showEmailConfirmation &&
    !protectedPage;
  const title = unknownPage
    ? t("page.notFound")
    : showEmailConfirmation
      ? t("profile.confirmEmail")
      : showPrivacy
        ? t("privacy.title")
        : showRegistration && !session
          ? t("auth.register")
          : !session && (showLogin || protectedPage)
            ? t("auth.signIn")
            : showProfile
              ? t("profile.heading")
              : showSheet
                ? t("sheet.heading")
                : page
                  ? t(pageTitles[page])
                  : null;

  useEffect(() => {
    if (!showCatalog)
      document.title = title ? `${title} · PlantPlan` : t("page.title");
  }, [showCatalog, title, t]);

  function signIn(nextSession) {
    activeSession.current = nextSession;
    storeSession(nextSession);
    setSession(nextSession);
    setExpired(false);
    setAuthNotice(null);
    const destination =
      protectedPage || showCatalog ? pathname + window.location.hash : homeHref;
    navigateTo(destination, { replace: true });
  }

  const signOut = useCallback((sessionExpired = false, token) => {
    if (token && token !== activeSession.current?.token) return;
    activeSession.current = null;
    storeSession(null);
    setSession(null);
    setExpired(sessionExpired);
  }, []);

  async function disconnect() {
    const token = activeSession.current?.token;
    if (!token) return;
    signOut(false, token);
    setAuthNotice(null);
    navigateTo(loginHref, { replace: true });
    try {
      await apiRequest("/auth/logout", {
        method: "POST",
        token,
        signal: AbortSignal.timeout(5000),
      });
    } catch (failure) {
      if (failure.status !== 401 && !activeSession.current)
        setAuthNotice("auth.logoutUnconfirmed");
    }
  }

  function passwordChanged(token) {
    if (activeSession.current?.token !== token) return;
    signOut(false, token);
    setAuthNotice("profile.saved");
    navigateTo(loginHref, { replace: true });
  }

  function updateProfile(token, user) {
    if (activeSession.current?.token !== token) return;
    const updatedSession = { ...activeSession.current, user };
    activeSession.current = updatedSession;
    storeSession(updatedSession);
    setSession(updatedSession);
  }

  function emailConfirmed(userId) {
    if (activeSession.current?.user?.id === userId) signOut();
  }

  function registered() {
    setExpired(false);
    setAuthNotice("auth.registered");
    navigateTo(loginHref, { replace: true });
  }

  return (
    <>
      <a className="skip-link" href="#contenido">
        {t("page.skipToContent")}
      </a>
      <Header user={session?.user} onSignOut={disconnect} />
      <main id="contenido" className="page-width" tabIndex={-1}>
        {unknownPage ? (
          <section
            className="cultivation-card bank-panel bank-page not-found-card"
            aria-labelledby="not-found-heading"
          >
            <h1 id="not-found-heading">{t("page.notFound")}</h1>
            <AppLink className="bank-button mt-3" href={homeHref}>
              {t("actions.backToDashboard")}
            </AppLink>
          </section>
        ) : showPrivacy ? (
          <PrivacyPage />
        ) : showEmailConfirmation ? (
          <ConfirmEmailPage
            signedIn={Boolean(session)}
            onConfirmed={emailConfirmed}
          />
        ) : showCatalog ? (
          <CatalogPage
            catalogId={catalogId}
            session={session}
            onLogin={signIn}
            expired={expired}
            onSignOut={signOut}
          />
        ) : session && page === "completedReminders" ? (
          <CompletedRemindersPage
            key={session.token}
            token={session.token}
            userId={session.user.id}
            onSignOut={signOut}
          />
        ) : session && showProfile ? (
          <ProfilePage
            key={session.token}
            session={session}
            onSignOut={signOut}
            onPasswordChanged={passwordChanged}
            onProfileUpdated={updateProfile}
          />
        ) : session ? (
          <SignedInContent
            key={session.token}
            token={session.token}
            userId={session.user.id}
            page={page}
            sheetId={showSheet ? sheetId : null}
            onSignOut={signOut}
          />
        ) : showRegistration ? (
          <RegisterForm onLogin={signIn} onRegistered={registered} />
        ) : showLogin || showProfile || page || showSheet ? (
          <LoginForm
            onLogin={signIn}
            expired={expired}
            notice={showLogin ? authNotice : null}
            prompt={
              showProfile
                ? "profile.signIn"
                : showLogin
                  ? "auth.dashboardPrompt"
                  : showSheet
                    ? "auth.sheetPrompt"
                    : `auth.${page}Prompt`
            }
          />
        ) : (
          <LandingPage onLogin={signIn} expired={expired} />
        )}
      </main>
      <footer className="site-footer page-width">
        <span className="flex items-center gap-2">
          <img
            src={`${import.meta.env.BASE_URL}favicon.svg`}
            width="24"
            height="24"
            alt=""
          />
          PlantPlan
        </span>
        <AppLink
          href={privacyHref}
          aria-current={showPrivacy ? "page" : undefined}
        >
          {t("privacy.title")}
        </AppLink>
      </footer>
    </>
  );
}
