
All notable changes to this module will be documented in this file.

## 1.2.0 - 2026-12-07

- Set `tomcat.version` to 10.1.62 (Spring Boot 3.2.2 ships 10.1.18, which has critical Trivy CVEs); same version the services use. No code change.
- Upgraded `tracer` to 2.9.3-SNAPSHOT (latest), same as the services.

## 1.1.0 - 2025-01-27

- Added localityCode, reviewStatus in AttendanceRegister
- Added StaffType enum in StaffPermission
- Added referenceIds, reviewStatus, isChildrenRequired in AttendanceRegisterSearchCriteria
- Updated MusterRoleSearchRequest with MusterRollSearchCriteria
- Added localityCode, ProcessInstance in Bill model
- Added localityCode, fromDate, toDate in BillCriteria