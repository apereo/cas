package org.apereo.cas.git;

import org.apereo.cas.configuration.model.support.git.services.BaseGitProperties;
import org.apereo.cas.configuration.support.Beans;
import org.apereo.cas.util.CollectionUtils;
import org.apereo.cas.util.LoggingUtils;
import org.apereo.cas.util.ResourceUtils;
import org.apereo.cas.util.function.FunctionUtils;
import org.apereo.cas.util.spring.SpringExpressionLanguageValueResolver;

import com.jcraft.jsch.JSch;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.Session;
import lombok.Builder;
import lombok.experimental.SuperBuilder;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.TransportConfigCallback;
import org.eclipse.jgit.api.errors.RefNotFoundException;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.transport.ChainingCredentialsProvider;
import org.eclipse.jgit.transport.CredentialsProvider;
import org.eclipse.jgit.transport.HttpTransport;
import org.eclipse.jgit.transport.NetRCCredentialsProvider;
import org.eclipse.jgit.transport.SshTransport;
import org.eclipse.jgit.transport.UsernamePasswordCredentialsProvider;
import org.eclipse.jgit.transport.http.JDKHttpConnectionFactory;
import org.eclipse.jgit.transport.http.apache.HttpClientConnectionFactory;
import org.eclipse.jgit.transport.ssh.jsch.JschConfigSessionFactory;
import org.eclipse.jgit.transport.ssh.jsch.OpenSshConfig;
import org.eclipse.jgit.util.FS;
import org.springframework.core.io.Resource;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * This is {@link GitRepositoryBuilder}.
 *
 * @author Misagh Moayyed
 * @since 6.1.0
 */
@SuperBuilder
@Slf4j
public class GitRepositoryBuilder {
    @Builder.Default
    private final List<CredentialsProvider> credentialsProviders = new ArrayList<>();

    private final String repositoryUri;

    private final Resource repositoryDirectory;

    private final String branchesToClone;

    private final String activeBranch;

    private final String privateKeyPath;

    private final String privateKeyPassphrase;

    private final String sshSessionPassword;

    private final long timeoutInSeconds;

    private final boolean signCommits;

    private final boolean rebase;

    private final boolean strictHostKeyChecking;

    private final boolean clearExistingIdentities;

    private final BaseGitProperties.HttpClientTypes httpClientType;

    private final class CasJschConfigSessionFactory extends JschConfigSessionFactory {
        @Override
        protected void configure(final OpenSshConfig.Host host, final Session session) {
            if (StringUtils.hasText(sshSessionPassword)) {
                session.setPassword(sshSessionPassword);
            }
            if (!strictHostKeyChecking) {
                session.setConfig("StrictHostKeyChecking", "no");
            }
        }

        @Override
        protected JSch createDefaultJSch(final FS fs) throws JSchException {
            val defaultJSch = super.createDefaultJSch(fs);
            if (clearExistingIdentities) {
                defaultJSch.removeAllIdentity();
            }

            if (StringUtils.hasText(privateKeyPath)) {
                defaultJSch.addIdentity(privateKeyPath, privateKeyPassphrase);
            }
            return defaultJSch;
        }
    }

    private static String getBranchPath(final String branchName) {
        return "refs/heads/" + branchName;
    }

    /**
     * The full name of the configured branch. Git resolves a short name to a tag before a branch of the same name,
     * so the active branch is always named by its full ref and a same-name tag is never checked out in its place.
     *
     * @return the full ref of the active branch
     */
    private String getActiveBranchRef() {
        return activeBranch.startsWith(Constants.R_HEADS) ? activeBranch : Constants.R_HEADS + activeBranch;
    }

    /**
     * New instance of git repository builder.
     *
     * @param props the registry
     * @return the git repository builder
     */
    public static GitRepositoryBuilder newInstance(final BaseGitProperties props) {
        val resolver = SpringExpressionLanguageValueResolver.getInstance();
        val builder = GitRepositoryBuilder.builder()
            .repositoryUri(resolver.resolve(props.getRepositoryUrl()))
            .activeBranch(resolver.resolve(props.getActiveBranch()))
            .branchesToClone(props.getBranchesToClone())
            .repositoryDirectory(props.getCloneDirectory().getLocation())
            .privateKeyPassphrase(props.getPrivateKeyPassphrase())
            .sshSessionPassword(props.getSshSessionPassword())
            .timeoutInSeconds(Beans.newDuration(props.getTimeout()).toSeconds())
            .signCommits(props.isSignCommits())
            .rebase(props.isRebase())
            .clearExistingIdentities(props.isClearExistingIdentities())
            .strictHostKeyChecking(props.isStrictHostKeyChecking())
            .httpClientType(props.getHttpClientType());
        if (StringUtils.hasText(props.getUsername())) {
            val providers = CollectionUtils.wrapList(
                new UsernamePasswordCredentialsProvider(props.getUsername(), props.getPassword()),
                new NetRCCredentialsProvider());
            builder.credentialsProviders(providers);
        }
        if (props.getPrivateKey().getLocation() != null) {
            val resource = ResourceUtils.prepareClasspathResourceIfNeeded(props.getPrivateKey().getLocation());
            if (resource != null && resource.exists()) {
                FunctionUtils.doUnchecked(__ -> builder.privateKeyPath(resource.getFile().getCanonicalPath()));
            }
        }
        return builder.build();
    }

    /**
     * Build git repository.
     *
     * @return the git repository
     */
    @SuppressWarnings("java:S2095")
    public GitRepository build() {
        try {
            val transportCallback = buildTransportConfigCallback();
            val providers = credentialsProviders.toArray(CredentialsProvider[]::new);
            if (repositoryDirectory.exists()) {
                LOGGER.debug("Using existing repository at [{}]", repositoryDirectory);
                return getExistingGitRepository(transportCallback);
            }
            return cloneGitRepository(transportCallback, providers);
        } catch (final Exception e) {
            LoggingUtils.error(LOGGER, e);
            throw new IllegalArgumentException(e.getMessage(), e);
        }
    }

    /**
     * Build transport config callback.
     *
     * @return the transport config callback
     */
    protected TransportConfigCallback buildTransportConfigCallback() {
        return transport -> {
            if (transport instanceof final SshTransport sshTransport) {
                val sshSessionFactory = new CasJschConfigSessionFactory();
                sshTransport.setSshSessionFactory(sshSessionFactory);
            }
            if (transport instanceof HttpTransport) {
                if (httpClientType == BaseGitProperties.HttpClientTypes.JDK) {
                    HttpTransport.setConnectionFactory(new JDKHttpConnectionFactory());
                } else if (httpClientType == BaseGitProperties.HttpClientTypes.HTTP_CLIENT) {
                    HttpTransport.setConnectionFactory(new HttpClientConnectionFactory());
                }
            }
        };
    }

    private GitRepository cloneGitRepository(final TransportConfigCallback transportCallback,
                                             final CredentialsProvider[] providers) throws Exception {
        val cloneCommand = Git.cloneRepository()
            .setProgressMonitor(new LoggingGitProgressMonitor())
            .setURI(repositoryUri)
            .setDirectory(repositoryDirectory.getFile())
            .setBranch(getActiveBranchRef())
            .setTimeout((int) timeoutInSeconds)
            .setTransportConfigCallback(transportCallback)
            .setCredentialsProvider(new ChainingCredentialsProvider(providers));

        if (!StringUtils.hasText(branchesToClone) || "*".equals(branchesToClone)) {
            cloneCommand.setCloneAllBranches(true);
        } else {
            cloneCommand.setBranchesToClone(StringUtils.commaDelimitedListToSet(branchesToClone)
                .stream()
                .map(GitRepositoryBuilder::getBranchPath)
                .collect(Collectors.toList()));
        }
        LOGGER.debug("Cloning repository to [{}] with branch [{}]", repositoryDirectory, activeBranch);
        return new DefaultGitRepository(cloneCommand.call(), credentialsProviders,
            transportCallback, timeoutInSeconds, signCommits, rebase);
    }


    private GitRepository getExistingGitRepository(final TransportConfigCallback transportCallback) throws Exception {
        val git = Git.open(repositoryDirectory.getFile());
        LOGGER.debug("Checking out the branch [{}] at [{}]", activeBranch, repositoryDirectory);
        try {
            git.checkout()
                .setName(getActiveBranchRef())
                .call();
        } catch (final RefNotFoundException e) {
            LOGGER.error("Unable to use the [{}] branch. Keeping the current branch. Error: [{}]", activeBranch, e.getMessage());
        }
        return new DefaultGitRepository(git, credentialsProviders, transportCallback,
            timeoutInSeconds, signCommits, rebase);
    }
}
