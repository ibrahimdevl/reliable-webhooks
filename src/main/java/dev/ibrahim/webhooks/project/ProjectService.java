package dev.ibrahim.webhooks.project;

import dev.ibrahim.webhooks.project.dto.CreateProjectRequest;
import dev.ibrahim.webhooks.project.dto.ProjectProvisioningResponse;
import dev.ibrahim.webhooks.security.ApiKeyCodec;
import dev.ibrahim.webhooks.security.ApiKeyHasher;
import dev.ibrahim.webhooks.security.ProjectApiKey;
import dev.ibrahim.webhooks.security.ProjectApiKeyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectApiKeyRepository apiKeyRepository;
    private final ApiKeyCodec apiKeyCodec;
    private final ApiKeyHasher apiKeyHasher;

    public ProjectService(
            ProjectRepository projectRepository,
            ProjectApiKeyRepository apiKeyRepository,
            ApiKeyCodec apiKeyCodec,
            ApiKeyHasher apiKeyHasher
    ) {
        this.projectRepository = projectRepository;
        this.apiKeyRepository = apiKeyRepository;
        this.apiKeyCodec = apiKeyCodec;
        this.apiKeyHasher = apiKeyHasher;
    }

    @Transactional
    public ProjectProvisioningResponse create(CreateProjectRequest request) {
        Project project = projectRepository.save(Project.create(request.name().trim()));
        ApiKeyCodec.GeneratedApiKey generated = apiKeyCodec.generate();
        apiKeyRepository.save(ProjectApiKey.create(
                project.getId(),
                generated.lookupId(),
                apiKeyHasher.hash(generated.token()),
                request.apiKeyName().trim()
        ));
        return new ProjectProvisioningResponse(
                project.getId(),
                project.getName(),
                request.apiKeyName().trim(),
                generated.token(),
                project.getCreatedAt()
        );
    }
}
