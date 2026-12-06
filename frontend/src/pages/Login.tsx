import { Navigate, useLocation, useNavigate } from "react-router-dom";
import axios from "axios";
import api from "@/lib/api";
import { LoginForm } from "@/components/login/LoginForm";
import { LoginLayout } from "@/components/login/LoginLayout";
import { GoogleButton } from "@/components/auth/GoogleButton";
import { getErrorMessage } from "@/lib/errors";
import { homeFor, startSession, type AuthData } from "@/lib/authSession";
import { saveSetupSession } from "@/lib/setupSession";

/** Batch 16: pansamantalang password = setup token lang, walang session */
interface SetupRequired {
  setup: true;
  setupToken: string;
  firstName: string;
}

function isSetup(data: unknown): data is SetupRequired {
  return typeof data === "object" && data !== null && (data as SetupRequired).setup === true
    && typeof (data as SetupRequired).setupToken === "string";
}

const LOGIN_ENDPOINTS = [
  "/auth/login",
  "/auth/director/login",
  "/auth/student/login",
];

export default function Login() {
  const navigate = useNavigate();
  // Galing sa "Log in again" (nag-expire ang login): ang datos sa device ay naghihintay pa
  const state = useLocation().state as { relogin?: boolean; setupAgain?: boolean } | null;
  const relogin = Boolean(state?.relogin);
  const setupAgain = Boolean(state?.setupAgain);

  if (localStorage.getItem("token")) {
    return <Navigate to={homeFor(localStorage.getItem("role"))} replace />;
  }

  // identifier = email O Student ID. Ipinapasa sa "email" field; ang backend ang nagre-resolve.
  async function handleLogin(identifier: string, password: string, shared: boolean) {
    let blockedMessage = "";
    let sawNetworkError = false;

    for (const endpoint of LOGIN_ENDPOINTS) {
      try {
        const response = await api.post<AuthData | SetupRequired>(endpoint, { email: identifier, password });
        if (isSetup(response.data)) {
          saveSetupSession({ token: response.data.setupToken, firstName: response.data.firstName ?? "", shared });
          navigate("/setup", { replace: true });
          return;
        }
        // Offline mode: "This is a shared computer" = walang itatabi sa device sa session na ito
        startSession(response.data, shared);
        navigate(homeFor(response.data.role), { replace: true });
        return;
      } catch (err) {
        if (axios.isAxiosError(err)) {
          if (!err.response) {
            sawNetworkError = true;
          } else if ((err.response.status === 403 || err.response.status === 429) && typeof err.response.data === "string") {
            blockedMessage = err.response.data;
          }
        }
      }
    }

    throw new Error(
      blockedMessage ||
        (sawNetworkError
          ? "Unable to reach the server. Please try again in a moment."
          : "Wrong email, Student ID, or password."),
    );
  }

  /** Sign in with Google: student lang; hindi gumagawa ng account (404 = mag-register muna) */
  async function handleGoogle(credential: string, nonce: string, shared: boolean) {
    try {
      const res = await api.post<AuthData>("/auth/student/google", { credential, nonce });
      startSession(res.data, shared);
      navigate(homeFor(res.data.role), { replace: true });
    } catch (err) {
      throw new Error(getErrorMessage(err, "Google sign-in didn't work. Please try again."), { cause: err });
    }
  }

  return (
    <LoginLayout>
      <LoginForm
        onSubmit={handleLogin}
        google={(shared) => (
          <GoogleButton
            purpose="signin"
            caption="For students. Registered with Google? Use this button."
            onCredential={(credential, nonce) => handleGoogle(credential, nonce, shared)}
          />
        )}
        notice={
          relogin
            ? "Your session expired. Log in again with the same account to send the changes saved on this device."
            : setupAgain
              ? "Please sign in again with your Student ID and temporary password to finish setting up your account."
              : undefined
        }
      />
    </LoginLayout>
  );
}
