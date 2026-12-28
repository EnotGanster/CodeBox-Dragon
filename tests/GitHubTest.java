package com.example.codeboxtest;
import java.io.*;

public class GitHubTest {
    public static void main(String[] args) throws Exception {
        String base="https://codeload.github.com/Example/Repo/zip/";
        assert DragonGitHub.archive("Example/Repo").toString().equals(base+"HEAD");
        assert DragonGitHub.archive("https://github.com/Example/Repo.git").toString().equals(base+"HEAD");
        assert DragonGitHub.archive("https://github.com/Example/Repo/tree/test/beta").toString().equals(base+"refs/heads/test/beta");
        for(String bad:new String[]{"https://example.org/a/b","a/b/tree/dev/../x","a/b?secret","https://github.com.evil/a/b","a/b/tree/../x"}) {
            try {DragonGitHub.archive(bad);throw new AssertionError(bad);} catch(IOException expected) { }
        }
        if(args.length==1) DragonGitHub.download(args[0],new File("gh-test.zip"));
        System.out.println("PASS GitHub paths");
    }
}
