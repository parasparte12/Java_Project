import { Link } from "react-router-dom";
import {
  ArrowRight,
  FolderGit2,
  MessageSquareCode,
  Sparkles,
} from "lucide-react";

import BrandMark from "../components/BrandMark";
import RepoLensIcon from "../components/RepoLensIcon";
import ModeToggle from "../components/ModeToggle";
import { getGithubLoginUrl } from "../lib/api";
import "./LandingPage.css";

const features = [
  {
    title: "Connect GitHub",
    body: "OAuth with repo scope for public and private repositories.",
    icon: FolderGit2,
  },
  {
    title: "Index with RAG",
    body: "Chunk and embed your code into Postgres + pgvector.",
    icon: Sparkles,
  },
  {
    title: "Ask anything",
    body: "Get grounded answers with clickable source citations.",
    icon: MessageSquareCode,
  },
];

export default function LandingPage() {
  return (
    <div className="landing-page">
      <div className="landing-glow" />

      <header className="landing-header">
        <Link to="/">
          <BrandMark />
        </Link>
        <div className="landing-header-actions">
          <ModeToggle />
          <Link to="/login" className="landing-button landing-button-ghost">
            Sign in
          </Link>
        </div>
      </header>

      <main className="landing-main">
        <section className="landing-hero">
          <RepoLensIcon className="landing-logo" />
          <div className="landing-hero-text">
            <h1 className="landing-title">RepoLens</h1>
            <p className="landing-subtitle">
              Connect GitHub, index any repository, and chat with your codebase
              using retrieval-augmented answers and citations.
            </p>
          </div>
          <div className="landing-actions">
            <a
              href={getGithubLoginUrl()}
              className="landing-button landing-button-primary"
            >
              <FolderGit2 size={16} />
              Continue with GitHub
              <ArrowRight size={16} />
            </a>
            <Link to="/login" className="landing-button landing-button-outline">
              See how it works
            </Link>
          </div>
        </section>

        <section className="landing-features">
          {features.map((item) => {
            const Icon = item.icon;

            return (
              <div key={item.title} className="landing-card">
                <div className="landing-card-icon">
                  <Icon size={20} />
                </div>
                <h2 className="landing-card-title">{item.title}</h2>
                <p className="landing-card-body">{item.body}</p>
              </div>
            );
          })}
        </section>
      </main>
    </div>
  );
}