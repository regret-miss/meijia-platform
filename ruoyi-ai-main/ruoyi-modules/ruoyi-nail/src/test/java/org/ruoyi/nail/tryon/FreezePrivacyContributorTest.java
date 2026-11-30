package org.ruoyi.nail.tryon;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.ruoyi.nail.handprofile.HandObjectMapper;
import java.util.List;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

@Tag("dev")
class FreezePrivacyContributorTest {
    @Test void privacyCancelsTasksAndRetiresOnlyOwnedObjectsWithoutEditingProfiles(){
        var repo=mock(FreezeRepository.class);var service=mock(FreezeService.class);var objects=mock(HandObjectMapper.class);
        var task=new FreezeTypes.Task();task.setObjectId(9L);when(repo.owned(7L)).thenReturn(List.of(task));
        var contributor=new FreezePrivacyContributor(repo,service,objects);
        assertTrue(contributor.deletionBlockers(7L).isEmpty());verify(repo).cancelOwner(7L);verify(objects).retire(9L);
        contributor.erase(7L);verify(repo).erase(7L);verifyNoMoreInteractions(objects);
    }
}
