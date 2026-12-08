import { DashboardLayout } from "@/components/DashboardLayout";
import { CoordinatorDashboard } from "@/components/dashboard/CoordinatorDashboard";
import { DirectorDashboard } from "@/components/dashboard/DirectorDashboard";

export default function Dashboard() {
  if (localStorage.getItem("role") === "COORDINATOR") {
    return (
      <DashboardLayout>
        <CoordinatorDashboard />
      </DashboardLayout>
    );
  }

  // Batch 24: buod para sa director (dating placeholder na may nakapirming "0")
  return (
    <DashboardLayout>
      <DirectorDashboard />
    </DashboardLayout>
  );
}
