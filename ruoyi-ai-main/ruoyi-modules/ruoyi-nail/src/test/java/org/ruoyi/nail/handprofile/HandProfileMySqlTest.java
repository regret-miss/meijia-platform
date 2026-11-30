package org.ruoyi.nail.handprofile;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mybatis.spring.SqlSessionTemplate;
import org.ruoyi.nail.consumer.mapper.*;
import org.ruoyi.nail.consumer.security.*;
import org.ruoyi.nail.consumer.service.*;
import org.ruoyi.nail.consumer.domain.AgreementType;
import org.ruoyi.nail.catalog.media.StyleImageValidator;
import org.ruoyi.nail.shared.exception.NailBusinessException;
import org.ruoyi.nail.testsupport.IsolatedMySqlDatabase;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.core.io.FileSystemResource;
import org.springframework.transaction.*;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import javax.sql.DataSource;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.ruoyi.nail.handprofile.HandProfileTypes.*;

@Tag("dev") @EnabledIfSystemProperty(named="nail.test.mysql",matches="true")
class HandProfileMySqlTest {
    static IsolatedMySqlDatabase database;
    static AnnotationConfigApplicationContext context;
    static JdbcTemplate jdbc;
    static HandProfileService service;
    static HandPhotoService photos;
    static HandProfileReviewService reviews;
    static HandObjectLifecycle lifecycle;
    static HandProfilePrivacyContributor privacy;
    static MemoryStorage storage;
    static TransactionTemplate tx;
    static final ConsumerPrincipal OWNER=new ConsumerPrincipal(10L,"tenant-a","h5");
    static final Instant NOW=Instant.parse("2026-09-13T00:00:00Z");
    static String key(){return UUID.randomUUID().toString();}
    @BeforeAll static void start(){
        database=IsolatedMySqlDatabase.start();context=new AnnotationConfigApplicationContext(Config.class);
        jdbc=new JdbcTemplate(database.dataSource());
        new ResourceDatabasePopulator(new FileSystemResource("../../docs/script/sql/nail/V031__consumer_identity_and_consent.sql"),
            new FileSystemResource("../../docs/script/sql/nail/V046__hand_profile_versioning.sql")).execute(database.dataSource());
        service=context.getBean(HandProfileService.class);photos=context.getBean(HandPhotoService.class);reviews=context.getBean(HandProfileReviewService.class);
        lifecycle=context.getBean(HandObjectLifecycle.class);privacy=context.getBean(HandProfilePrivacyContributor.class);storage=context.getBean(MemoryStorage.class);
        tx=new TransactionTemplate(context.getBean(PlatformTransactionManager.class));tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }
    @AfterAll static void stop(){if(context!=null)context.close();if(database!=null)database.close();}
    @BeforeEach void clean(){
        for(String table:List.of("nail_hand_action","nail_hand_profile_version","nail_hand_calibration","nail_hand_measurement_size","nail_hand_measurement","nail_hand_photo","nail_hand_object","nail_hand_profile",
            "nail_consumer_data_access","nail_consumer_mutation","nail_consumer_consent","nail_agreement","nail_consumer_tenant","nail_consumer"))jdbc.update("DELETE FROM "+table);
        jdbc.update("INSERT INTO nail_consumer(id,display_name) VALUES(10,'owner'),(11,'other')");
        jdbc.update("INSERT INTO nail_consumer_tenant(consumer_id,tenant_id) VALUES(10,'tenant-a'),(10,'tenant-b'),(11,'tenant-a')");
        var agreement=context.getBean(ConsumerAgreementService.class).publish(AgreementType.HAND_PHOTO,"test-v1","手部照片处理","测试协议",1L);
        context.getBean(ConsumerConsentService.class).accept(OWNER,AgreementType.HAND_PHOTO,agreement.getId(),key(),new ConsumerConsentService.Evidence("127.0.0.1","fixture"));
        storage.objects.clear();storage.failPut=false;storage.failDelete=false;
    }
    byte[] image() throws Exception {
        var image=new java.awt.image.BufferedImage(128,128,java.awt.image.BufferedImage.TYPE_INT_RGB);
        var g=image.createGraphics();g.setColor(java.awt.Color.GRAY);g.fillRect(0,0,128,128);g.dispose();
        var out=new java.io.ByteArrayOutputStream();javax.imageio.ImageIO.write(image,"png",out);return out.toByteArray();
    }
    List<Size> sizes(){return Arrays.stream(Finger.values()).map(f->new Size(f,new BigDecimal("12.30"),new BigDecimal("18.20"))).toList();}
    ProfileView ready() throws Exception {
        var p=service.create(OWNER,key());Long id=Long.valueOf(p.id());
        p=photos.upload(OWNER,id,Side.LEFT,p.version(),image(),"image/png",key());
        p=photos.upload(OWNER,id,Side.RIGHT,p.version(),image(),"image/png",key());
        p=service.submitMeasurement(OWNER,id,new MeasurementInput(p.version(),MeasurementSource.KIT,sizes()),key());
        return service.submit(OWNER,id,new VersionCommand(p.version()),key());
    }
    ProfileView pass(ProfileView row){return reviews.calibrate("tenant-a",100L,Long.valueOf(row.id()),new CalibrationInput(row.version(),Long.valueOf(row.measurementId()),CalibrationResult.PASS,"尺寸与照片核验通过"),key());}
    @Test void migrationAndConfirmationPreserveActualMeasurements() throws Exception {
        var row=pass(ready());assertEquals("AWAITING_CONFIRMATION",row.status());assertNull(row.confirmedVersionId());
        Long version=Long.valueOf(row.candidateVersionId());var snapshot=service.version(OWNER,version);
        assertFalse(snapshot.confirmed());assertEquals(sizes().size(),snapshot.snapshot().sizes().size());assertEquals(new BigDecimal("12.30"),snapshot.snapshot().sizes().get(0).widthMm());
        assertEquals("KIT",snapshot.snapshot().source());assertEquals(2,snapshot.snapshot().photoIds().size());
        var confirmed=service.confirm(OWNER,version,new VersionCommand(row.version()),key());assertTrue(confirmed.confirmed());
        var current=service.current(OWNER);var changed=sizes().stream().map(s->new Size(s.finger(),new BigDecimal("13.00"),s.lengthMm())).toList();
        service.submitMeasurement(OWNER,Long.valueOf(row.id()),new MeasurementInput(current.version(),MeasurementSource.KIT,changed),key());
        assertEquals(snapshot.snapshot(),service.version(OWNER,version).snapshot());assertEquals(version.toString(),service.current(OWNER).confirmedVersionId());
    }
    @Test void staleSessionAndWithdrawnConsentStopWritesBeforeObjectUpload() throws Exception {
        var row=service.create(OWNER,key());byte[] bytes=image();
        jdbc.update("UPDATE nail_consumer SET session_epoch=1 WHERE id=10");
        assertThrows(NailBusinessException.class,()->photos.upload(OWNER,Long.valueOf(row.id()),Side.LEFT,0,bytes,"image/png",key()));assertTrue(storage.objects.isEmpty());
        jdbc.update("UPDATE nail_consumer SET session_epoch=0 WHERE id=10");
        context.getBean(ConsumerConsentService.class).withdraw(OWNER,AgreementType.HAND_PHOTO,key(),new ConsumerConsentService.Evidence("local","test"));
        assertThrows(NailBusinessException.class,()->photos.upload(OWNER,Long.valueOf(row.id()),Side.LEFT,0,bytes,"image/png",key()));assertTrue(storage.objects.isEmpty());
    }
    @Test void ownershipAndMeasurementOriginCannotBeForged() throws Exception {
        var row=ready();Long id=Long.valueOf(row.id());
        var other=new ConsumerPrincipal(11L,"tenant-a","h5");
        assertThrows(NailBusinessException.class,()->service.submitMeasurement(other,id,new MeasurementInput(row.version(),MeasurementSource.KIT,sizes()),key()));
        assertThrows(NailBusinessException.class,()->reviews.get("tenant-b",100L,id,key()));
        assertThrows(NailBusinessException.class,()->service.submitMeasurement(OWNER,id,new MeasurementInput(row.version(),MeasurementSource.STORE,sizes()),key()));
        assertThrows(NailBusinessException.class,()->reviews.calibrate("tenant-a",100L,id,new CalibrationInput(row.version(),1234L,CalibrationResult.PASS,"wrong set"),key()));
    }
    @Test void invalidTenFingerSetAndStaleVersionLeaveNoMeasurementRows(){
        var row=service.create(OWNER,key());Long id=Long.valueOf(row.id());var duplicate=new ArrayList<>(sizes());duplicate.set(9,duplicate.get(0));
        assertThrows(NailBusinessException.class,()->service.submitMeasurement(OWNER,id,new MeasurementInput(0,MeasurementSource.KIT,duplicate),key()));
        assertThrows(NailBusinessException.class,()->service.submitMeasurement(OWNER,id,new MeasurementInput(8,MeasurementSource.KIT,sizes()),key()));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM nail_hand_measurement",Integer.class));
    }
    @Test void photoReplacementRollbackNeverDestroysPreviousImage() throws Exception {
        var row=service.create(OWNER,key());Long id=Long.valueOf(row.id());byte[] bytes=image();row=photos.upload(OWNER,id,Side.LEFT,0,bytes,"image/png",key());
        Long first=Long.valueOf(row.photos().get(0).id());byte[] before=photos.read(OWNER,first,key());int version=row.version();
        tx.executeWithoutResult(s->{photos.upload(OWNER,id,Side.LEFT,version,bytes,"image/png",key());s.setRollbackOnly();});
        assertArrayEquals(before,photos.read(OWNER,first,key()));assertEquals(first.toString(),service.current(OWNER).photos().get(0).id());
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM nail_hand_object WHERE status='STAGED'",Integer.class));
        jdbc.update("UPDATE nail_hand_object SET expires_at='2000-01-01' WHERE status='STAGED'");for(Long due:lifecycle.due())lifecycle.deleteDue(due);
        assertEquals(1,storage.objects.size());assertArrayEquals(before,photos.read(OWNER,first,key()));
    }
    @Test void uploadIsSanitizedAndReadIsRevokedOnDeletion() throws Exception {
        var row=service.create(OWNER,key());Long id=Long.valueOf(row.id());byte[] png=image();
        var payload=new java.io.ByteArrayOutputStream();payload.write(png);payload.write("GPS-secret".getBytes());
        row=photos.upload(OWNER,id,Side.LEFT,row.version(),payload.toByteArray(),"image/png",key());Long imageId=Long.valueOf(row.photos().get(0).id());
        byte[] clean=photos.read(OWNER,imageId,key());assertEquals(255,clean[0]&255);assertFalse(new String(clean,java.nio.charset.StandardCharsets.ISO_8859_1).contains("GPS-secret"));
        photos.delete(OWNER,id,Side.LEFT,row.version(),key());
        assertThrows(NailBusinessException.class,()->photos.read(OWNER,imageId,key()));for(Long due:lifecycle.due())lifecycle.deleteDue(due);assertTrue(storage.objects.isEmpty());
    }
    @Test void calibrationRequiresSubmittedCompletePhotosAndOwnerConfirmation() throws Exception {
        var row=ready();Long id=Long.valueOf(row.id());
        jdbc.update("UPDATE nail_hand_object SET expires_at='2000-01-01'");
        assertThrows(NailBusinessException.class,()->pass(row));assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM nail_hand_profile_version",Integer.class));
        var retake=reviews.calibrate("tenant-a",100L,id,new CalibrationInput(row.version(),Long.valueOf(row.measurementId()),CalibrationResult.RETAKE_PHOTO,"请补拍"),key());assertEquals("RETAKE_PHOTO",retake.status());
        var uploaded=photos.upload(OWNER,id,Side.LEFT,retake.version(),image(),"image/png",key());assertEquals("DRAFT",uploaded.status());
    }
    @Test void concurrentCreateAndPublicationReplayAreSingleCommands() throws Exception {
        String request=key();var pool=Executors.newFixedThreadPool(4);
        try{
            List<Callable<String>> tasks=new ArrayList<>();for(int i=0;i<8;i++)tasks.add(()->service.create(OWNER,request).id());
            Set<String> ids=new HashSet<>();for(var f:pool.invokeAll(tasks))ids.add(f.get(10,TimeUnit.SECONDS));assertEquals(1,ids.size());
            var row=ready();Long id=Long.valueOf(row.id());String reviewRequest=key();var input=new CalibrationInput(row.version(),Long.valueOf(row.measurementId()),CalibrationResult.PASS,"通过");
            List<Callable<String>> commands=new ArrayList<>();for(int i=0;i<8;i++)commands.add(()->reviews.calibrate("tenant-a",100L,id,input,reviewRequest).candidateVersionId());
            Set<String> versions=new HashSet<>();for(var f:pool.invokeAll(commands))versions.add(f.get(10,TimeUnit.SECONDS));assertEquals(1,versions.size());
            assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM nail_hand_profile_version",Integer.class));
        }finally{pool.shutdownNow();}
    }
    @Test void privacyExportContainsDataAndErasureWaitsForRetryableObjectDeletion() throws Exception {
        var row=pass(ready());
        String exported=tx.execute(s->{try{return new ObjectMapper().writeValueAsString(privacy.exportData(10L));}catch(Exception e){throw new RuntimeException(e);}});
        assertTrue(exported.contains("12.30"));assertFalse(exported.contains("available-on-request"));assertFalse(exported.contains("objectKey"));
        assertEquals(List.of("HAND_PHOTO_ERASURE_PENDING"),tx.execute(s->privacy.deletionBlockers(10L)));
        storage.failDelete=true;for(Long due:lifecycle.due())assertThrows(IllegalStateException.class,()->lifecycle.deleteDue(due));
        assertThrows(IllegalStateException.class,()->tx.execute(s->privacy.erase(10L)));assertFalse(storage.objects.isEmpty());
        storage.failDelete=false;for(Long due:lifecycle.due())lifecycle.deleteDue(due);
        assertTrue(tx.execute(s->privacy.deletionBlockers(10L)).isEmpty());tx.execute(s->privacy.erase(10L));tx.execute(s->privacy.erase(10L));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM nail_hand_measurement_size",Integer.class));assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM nail_hand_profile",Integer.class));assertTrue(storage.objects.isEmpty());
    }
    @Test void failedUploadHasDurableCleanupReceipt() throws Exception {
        var row=service.create(OWNER,key());storage.failPut=true;byte[] bytes=image();
        assertThrows(IllegalStateException.class,()->photos.upload(OWNER,Long.valueOf(row.id()),Side.LEFT,0,bytes,"image/png",key()));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM nail_hand_object WHERE status='STAGED'",Integer.class));
        assertTrue(service.current(OWNER).photos().isEmpty());
        jdbc.update("UPDATE nail_hand_object SET expires_at='2000-01-01'");for(Long due:lifecycle.due())lifecycle.deleteDue(due);assertTrue(storage.objects.isEmpty());
    }
    static class MemoryStorage implements HandProfileStorage {
        final Map<String,byte[]> objects=new ConcurrentHashMap<>();boolean failPut,failDelete;
        public void put(String key,byte[] bytes,String mime){objects.put(key,bytes.clone());if(failPut)throw new IllegalStateException("upload failed");}
        public byte[] read(String key,int max){return objects.get(key).clone();}
        public void delete(String key){if(failDelete)throw new IllegalStateException("delete failed");objects.remove(key);}
    }
    @Configuration(proxyBeanMethods=false) @EnableTransactionManagement(proxyTargetClass=true)
    static class Config {
        @Bean DataSource ds(){return database.dataSource();}
        @Bean PlatformTransactionManager transactionManager(DataSource ds){return new DataSourceTransactionManager(ds);}
        @Bean SqlSessionFactory factory(DataSource ds)throws Exception{
            var config=new MybatisConfiguration();config.setMapUnderscoreToCamelCase(true);
            for(var type:List.of(HandProfileMapper.class,HandObjectMapper.class,HandProfilePrivacyMapper.class,ConsumerIdentityMapper.class,ConsumerConsentMapper.class,ConsumerMutationMapper.class,ConsumerAccessMapper.class))config.addMapper(type);
            var factory=new MybatisSqlSessionFactoryBean();factory.setDataSource(ds);factory.setConfiguration(config);return factory.getObject();
        }
        @Bean HandProfileMapper mapper(SqlSessionFactory f){return new SqlSessionTemplate(f).getMapper(HandProfileMapper.class);}
        @Bean HandObjectMapper objects(SqlSessionFactory f){return new SqlSessionTemplate(f).getMapper(HandObjectMapper.class);}
        @Bean HandProfilePrivacyMapper privacyMapper(SqlSessionFactory f){return new SqlSessionTemplate(f).getMapper(HandProfilePrivacyMapper.class);}
        @Bean ConsumerIdentityMapper identities(SqlSessionFactory f){return new SqlSessionTemplate(f).getMapper(ConsumerIdentityMapper.class);}
        @Bean ConsumerConsentMapper consentMapper(SqlSessionFactory f){return new SqlSessionTemplate(f).getMapper(ConsumerConsentMapper.class);}
        @Bean ConsumerAccessMapper access(SqlSessionFactory f){return new SqlSessionTemplate(f).getMapper(ConsumerAccessMapper.class);}
        @Bean ConsumerMutationMapper mutationsMapper(SqlSessionFactory f){return new SqlSessionTemplate(f).getMapper(ConsumerMutationMapper.class);}
        @Bean ConsumerMutationService mutations(ConsumerIdentityMapper i,ConsumerMutationMapper m){return new ConsumerMutationService(i,m);}
        @Bean ConsumerAgreementService agreements(ConsumerConsentMapper m){return new ConsumerAgreementService(m);}
        @Bean ConsumerConsentService consents(ConsumerConsentMapper m,ConsumerIdentityMapper i){byte[] k=new byte[32];Arrays.fill(k,(byte)9);return new ConsumerConsentService(m,i,new ConsumerDataCipher(Base64.getEncoder().encodeToString(k),Base64.getEncoder().encodeToString(new byte[32])));}
        @Bean(destroyMethod="close") ValidatorFactory validation(){return Validation.buildDefaultValidatorFactory();}
        @Bean HandProfileSupport support(ConsumerIdentityMapper i,ValidatorFactory v){return new HandProfileSupport(i,v.getValidator(),new ObjectMapper().findAndRegisterModules(),Clock.fixed(NOW,ZoneOffset.UTC));}
        @Bean HandProfileQueries queries(HandProfileMapper m,HandProfileSupport s){return new HandProfileQueries(m,s);}
        @Bean HandProfileService service(HandProfileMapper m,ConsumerMutationService mu,ConsumerConsentService c,HandProfileSupport s,HandProfileQueries q){return new HandProfileService(m,mu,c,s,q);}
        @Bean MemoryStorage storage(){return new MemoryStorage();}
        @Bean HandObjectLifecycle lifecycle(HandObjectMapper o,MemoryStorage st,HandProfileSupport s){return new HandObjectLifecycle(o,st,s);}
        @Bean HandPhotoService photos(HandProfileMapper m,HandObjectMapper o,HandObjectLifecycle l,MemoryStorage st,HandProfileSupport s,HandProfileQueries q,ConsumerConsentService c,ConsumerMutationService mu,ConsumerAccessMapper a){return new HandPhotoService(m,o,l,st,new HandPhotoImage(new StyleImageValidator()),s,q,c,mu,a,30);}
        @Bean HandProfileReviewService reviews(HandProfileMapper m,HandProfileSupport s,HandProfileQueries q,ConsumerIdentityMapper i,ConsumerAccessMapper a,ConsumerConsentService c){return new HandProfileReviewService(m,s,q,i,a,c);}
        @Bean HandProfilePrivacyContributor privacy(HandProfilePrivacyMapper p,HandProfileMapper m,HandObjectMapper o,HandProfileQueries q){return new HandProfilePrivacyContributor(p,m,o,q);}
    }
}
