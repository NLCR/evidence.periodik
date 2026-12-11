package cz.incad.nkp.inprove.permonikapi.owner;

import static cz.incad.nkp.inprove.permonikapi.audit.AuditableDefinition.DELETED_FIELD;

import cz.incad.nkp.inprove.permonikapi.common.DenormalizationService;
import cz.incad.nkp.inprove.permonikapi.owner.dto.CreatableOwnerDTO;
import cz.incad.nkp.inprove.permonikapi.owner.mapper.CreatableOwnerMapper;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.solr.client.solrj.SolrClient;
import org.apache.solr.client.solrj.SolrServerException;
import org.apache.solr.client.solrj.request.SolrQuery;
import org.apache.solr.client.solrj.response.QueryResponse;
import org.apache.solr.client.solrj.util.ClientUtils;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class OwnerService implements OwnerDefinition {

    private final SolrClient solrClient;
    private final CreatableOwnerMapper creatableOwnerMapper;
    private final DenormalizationService denormalizationService;

    public List<Owner> getOwners() throws SolrServerException, IOException {
        SolrQuery solrQuery = new SolrQuery("*:*");
        solrQuery.addFilterQuery("-" + DELETED_FIELD + ":[* TO *]");
        solrQuery.setRows(100000);
        solrQuery.setSort(NAME_SORT_FIELD, SolrQuery.ORDER.asc);

        QueryResponse response = solrClient.query(OWNER_CORE_NAME, solrQuery);

        return response.getBeans(Owner.class);
    }

    public void updateOwner(String ownerId, Owner owner) throws SolrServerException, IOException {
        SolrQuery solrQuery = new SolrQuery("*:*");
        solrQuery.addFilterQuery(ID_FIELD + ":\"" + ClientUtils.escapeQueryChars(ownerId) + "\"");
        solrQuery.setRows(1);

        QueryResponse response = solrClient.query(OWNER_CORE_NAME, solrQuery);

        List<Owner> ownerList = response.getBeans(Owner.class);

        if (ownerList.isEmpty()) {
            throw new RuntimeException("Owner not found");
        }

        owner.preUpdate();

        try {
            solrClient.addBean(OWNER_CORE_NAME, owner);
            solrClient.commit(OWNER_CORE_NAME);

            denormalizationService.updateOwnerInVolumes(
                    ownerId, owner.getName(), owner.getShorthand(), owner.getSigla());
            denormalizationService.updateOwnerInSpecimens(
                    ownerId, owner.getName(), owner.getShorthand(), owner.getSigla());

            log.info("Owner {} successfully updated", owner.getId());
        } catch (Exception e) {
            throw new RuntimeException("Failed to update owner", e);
        }
    }

    public void createOwner(CreatableOwnerDTO owner) throws SolrServerException, IOException {
        SolrQuery solrQuery = new SolrQuery("*:*");
        solrQuery.addFilterQuery("-" + DELETED_FIELD + ":[* TO *]");
        solrQuery.addFilterQuery(
                SHORTHAND_SEARCH_FIELD
                        + ":\""
                        + ClientUtils.escapeQueryChars(owner.shorthand())
                        + "\" OR "
                        + SIGLA_SEARCH_FIELD
                        + ":\""
                        + ClientUtils.escapeQueryChars(owner.sigla())
                        + "\"");
        solrQuery.setRows(1);

        QueryResponse response = solrClient.query(OWNER_CORE_NAME, solrQuery);

        List<Owner> ownerList = response.getBeans(Owner.class);

        if (!ownerList.isEmpty()) {
            throw new RuntimeException("Owner with this shorthand already exists");
        }

        Owner newOwner = new Owner();
        creatableOwnerMapper.createOwner(owner, newOwner);

        newOwner.prePersist();

        try {
            solrClient.addBean(OWNER_CORE_NAME, newOwner);
            solrClient.commit(OWNER_CORE_NAME);
            log.info("Owner {} successfully created", owner);
        } catch (Exception e) {
            throw new RuntimeException("Failed to create owner", e);
        }
    }
}
