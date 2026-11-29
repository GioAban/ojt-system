import { Navigate, useLocation, useNavigate } from "react-router-dom";
import axios from "axios";
import api from "@/lib/api";
import { LoginForm } from "@/components/login/LoginForm";
import { LoginLayout } from "@/components/login/LoginLayout";
import { GoogleButton } from "@/components/auth/GoogleButton";
import { getErrorMessage } from "@/lib/errors";
import { homeFor, startSession, type AuthData } from "@/lib/authSession";

const LOGIN_ENDPOINTS = [
  "/auth/login",
  "/auth/director/login",
  "/auth/student/login",
];

export default function Login() {
  const navigate = useNavigate();
  // Galing sa "Log in again" (nag-expire ang login): ang datos sa device ay naghihintay pa
  const relogin = Boolean((useLocation().state as { relogin?: boolean } | null)?.relogin);

  if (localStorage.getItem("token")) {
    return <Navigate to={homeFor(localStorage.getItem("role"))} replace />;
  }

  // identifier = email O Student ID. Ipinapasa sa "email" field; ang backend ang nagre-resolve.
  async function handleLogin(identifier: string, password: string, shared: boolean) {
    let blockedMessage = "";
    let sawNetworkError = false;

    for (const endpoint of LOGIN_ENDPOINTS) {
      try {
        const response = await api.post<AuthData>(endpoint, { email: identifier, password });
        // Offline mode: "This is a shared computer" = walang itatabi sa device sa session na ito
        startSession(response.data, shared);
        // Kapag default password pa ang gamit ng student, ipapalit muna
        if (response.data.mustChangePassword) {
          navigate("/change-password", { replace: true });
        } else {
          navigate(homeFor(response.data.role), { replace: true });
        }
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
        notice={relogin ? "Your session expired. Log in again with the same account to send the changes saved on this device." : undefined}
      />
    </LoginLayout>
  );
}
