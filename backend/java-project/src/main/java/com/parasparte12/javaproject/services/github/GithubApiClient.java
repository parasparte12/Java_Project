package com.parasparte12.javaproject.services.github;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class GithubApiClient {

    private static final String API_BASE = "https://api.github.com";

    private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST_MAP = new ParameterizedTypeReference<>() {
    };
    private static final ParameterizedTypeReference<Map<String, Object>> MAP = new ParameterizedTypeReference<>() {
    };

    private final RestClient.Builder restClientBuilder;

    public List<Map<String, Object>> listUserRepos(String accessToken) {
        List<Map<String, Object>> all = new ArrayList<>();
        int page = 1;
        while (page <= 10) {
            final int currentPage = page;
            List<Map<String, Object>> pageRepos = client(accessToken)
                    .get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/user/repos")
                            .queryParam("affiliation", "owner,collaborator,organization_member")
                            .queryParam("sort", "updated")
                            .queryParam("per_page", 100)
                            .queryParam("page", currentPage)
                            .build())
                    .retrieve()
                    .body(LIST_MAP);
            if (pageRepos == null || pageRepos.isEmpty()) {
                break;
            }
            all.addAll(pageRepos);
            if (pageRepos.size() < 100) {
                break;
            }
            page++;
        }
        return all;
    }

    /** All files of the repository at {@code ref} (a branch name or a commit SHA), with their blob SHAs. */
    public Map<String, Object> getRepoTree(String accessToken, String owner, String repo, String ref) {
        return client(accessToken)
                .get()
                .uri("/repos/{owner}/{repo}/git/trees/{ref}?recursive=1", owner, repo, ref)
                .retrieve()
                .body(MAP);
    }

    /**
     * Latest commit SHA of a branch. Asks GitHub for the SHA only (a few bytes), so it is cheap enough
     * to call when checking whether an index is still up to date.
     */
    public String getHeadCommitSha(String accessToken, String owner, String repo, String branch) {
        String sha = client(accessToken)
                .get()
                .uri("/repos/{owner}/{repo}/commits/{ref}", owner, repo, branch)
                .header(HttpHeaders.ACCEPT, "application/vnd.github.sha")
                .retrieve()
                .body(String.class);
        if (sha == null || sha.isBlank()) {
            throw new IllegalStateException("GitHub returned no commit for branch " + branch);
        }
        return sha.trim();
    }

    /**
     * Content of one file version by its blob SHA (from the tree). Unlike reading by path, this always
     * returns exactly the version the SHA describes, even if the branch moved on in the meantime.
     */
    public String getBlobContent(String accessToken, String owner, String repo, String blobSha) {
        Map<String, Object> body = client(accessToken)
                .get()
                .uri("/repos/{owner}/{repo}/git/blobs/{sha}", owner, repo, blobSha)
                .retrieve()
                .body(MAP);
        return decodeContent(body);
    }

    private static String decodeContent(Map<String, Object> body) {
        if (body == null) {
            return null;
        }
        Object encoding = body.get("encoding");
        Object content = body.get("content");
        if (content == null) {
            return null;
        }
        if ("base64".equals(String.valueOf(encoding))) {
            String raw = String.valueOf(content).replaceAll("\\s", "");
            return new String(Base64.getDecoder().decode(raw), StandardCharsets.UTF_8);
        }
        return String.valueOf(content);
    }

    private RestClient client(String accessToken) {
        return restClientBuilder
                .clone()
                .baseUrl(API_BASE)
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .defaultHeader(HttpHeaders.ACCEPT, "application/vnd.github+json")
                .defaultHeader("X-GitHub-Api-Version", "2022-11-28")
                .defaultHeader(HttpHeaders.USER_AGENT, "DevPilot")
                .build();
    }
}