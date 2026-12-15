/**
 * @file isolation.test.ts
 * @module modules/auth
 * @description TDD test suite verifying strict multi-landlord tenant, room, and dashboard isolation.
 */

import { describe, it, expect, vi, beforeEach } from 'vitest';
import { Request, Response } from 'express';

const mockDb = vi.hoisted(() => ({
  select: vi.fn(),
  update: vi.fn(),
  delete: vi.fn(),
  insert: vi.fn(),
  query: {
    tenants: {
      findMany: vi.fn(),
      findFirst: vi.fn(),
    },
    payments: {
      findMany: vi.fn(),
    },
  },
}));

vi.mock('../../db', () => ({ db: mockDb }));

import { getProfileHandler } from './auth.controller';
import { getDashboardOverviewHandler } from '../dashboard/dashboard.controller';
import { updateRoomHandler, deleteRoomHandler } from '../rooms/rooms.controller';
import {
  getTenantByIdHandler,
  createTenantHandler,
  updateTenantHandler,
  deleteTenantHandler,
} from '../tenants/tenants.controller';

function makeRes() {
  const res: Partial<Response> = {};
  res.status = vi.fn().mockReturnValue(res);
  res.json = vi.fn().mockReturnValue(res);
  return res as Response & { status: ReturnType<typeof vi.fn>; json: ReturnType<typeof vi.fn> };
}

describe('Multi-Landlord Data Isolation', () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it('dashboard overview returns empty recentTransactions when landlord has no tenants (no global leak)', async () => {
    // Rooms select returns []
    mockDb.select.mockImplementationOnce(() => ({
      from: vi.fn().mockReturnValue({
        where: vi.fn().mockResolvedValue([]),
      }),
    }));
    // Active tenants query returns []
    mockDb.query.tenants.findMany.mockResolvedValueOnce([]);
    // All landlord tenant IDs select returns []
    mockDb.select.mockImplementationOnce(() => ({
      from: vi.fn().mockReturnValue({
        where: vi.fn().mockResolvedValue([]),
      }),
    }));

    const req = { user: { userId: 'landlord-B' } } as unknown as Request;
    const res = makeRes();

    await getDashboardOverviewHandler(req, res);

    expect(mockDb.query.payments.findMany).not.toHaveBeenCalled();
    expect(res.status).toHaveBeenCalledWith(200);
    expect(res.json).toHaveBeenCalledWith(
      expect.objectContaining({
        recentTransactions: [],
      })
    );
  });

  it('dashboard overview scopes recentPayments query when landlord has tenants', async () => {
    mockDb.select.mockImplementationOnce(() => ({
      from: vi.fn().mockReturnValue({
        where: vi.fn().mockResolvedValue([]),
      }),
    }));
    mockDb.query.tenants.findMany.mockResolvedValueOnce([]);
    mockDb.select.mockImplementationOnce(() => ({
      from: vi.fn().mockReturnValue({
        where: vi.fn().mockResolvedValue([{ id: 'tenant-B1' }]),
      }),
    }));
    mockDb.query.payments.findMany.mockResolvedValueOnce([]);

    const req = { user: { userId: 'landlord-B' } } as unknown as Request;
    const res = makeRes();

    await getDashboardOverviewHandler(req, res);

    expect(mockDb.query.payments.findMany).toHaveBeenCalledWith(
      expect.objectContaining({
        where: expect.anything(),
      })
    );
  });

  it('updateRoomHandler returns 404 when room does not belong to authenticated landlord', async () => {
    mockDb.update.mockReturnValue({
      set: vi.fn().mockReturnValue({
        where: vi.fn().mockReturnValue({
          returning: vi.fn().mockResolvedValue([]),
        }),
      }),
    });

    const req = {
      params: { id: 'room-owned-by-A' },
      body: { floor: 2 },
      user: { userId: 'landlord-B' },
    } as unknown as Request;
    const res = makeRes();

    await updateRoomHandler(req, res);

    expect(res.status).toHaveBeenCalledWith(404);
  });

  it('deleteRoomHandler returns 404 before deleting when room belongs to another landlord', async () => {
    // Ownership check returns []
    mockDb.select.mockImplementationOnce(() => ({
      from: vi.fn().mockReturnValue({
        where: vi.fn().mockReturnValue({
          limit: vi.fn().mockResolvedValue([]),
        }),
      }),
    }));

    const req = {
      params: { id: 'room-owned-by-A' },
      user: { userId: 'landlord-B' },
    } as unknown as Request;
    const res = makeRes();

    await deleteRoomHandler(req, res);

    expect(mockDb.delete).not.toHaveBeenCalled();
    expect(res.status).toHaveBeenCalledWith(404);
  });

  it('getTenantByIdHandler returns 404 when tenant belongs to another landlord', async () => {
    mockDb.query.tenants.findFirst.mockResolvedValueOnce(undefined);

    const req = {
      params: { id: 'tenant-owned-by-A' },
      user: { userId: 'landlord-B' },
    } as unknown as Request;
    const res = makeRes();

    await getTenantByIdHandler(req, res);

    const callArg = mockDb.query.tenants.findFirst.mock.calls[0][0];
    expect(callArg.where).toBeDefined();
    expect(res.status).toHaveBeenCalledWith(404);
  });

  it('createTenantHandler rejects assigning a room owned by another landlord', async () => {
    mockDb.select.mockImplementationOnce(() => ({
      from: vi.fn().mockReturnValue({
        where: vi.fn().mockReturnValue({
          limit: vi.fn().mockResolvedValue([]),
        }),
      }),
    }));

    const req = {
      body: {
        name: 'Test Tenant',
        phone: '9876543210',
        roomId: '11111111-1111-4111-8111-111111111111',
        allottedPrice: 5000,
      },
      user: { userId: 'landlord-B' },
    } as unknown as Request;
    const res = makeRes();

    await createTenantHandler(req, res);

    expect(mockDb.insert).not.toHaveBeenCalled();
    expect(res.status).toHaveBeenCalledWith(404);
  });

  it('updateTenantHandler and deleteTenantHandler return 404 for another landlord tenant', async () => {
    mockDb.update.mockReturnValue({
      set: vi.fn().mockReturnValue({
        where: vi.fn().mockReturnValue({
          returning: vi.fn().mockResolvedValue([]),
        }),
      }),
    });
    mockDb.select.mockImplementationOnce(() => ({
      from: vi.fn().mockReturnValue({
        where: vi.fn().mockReturnValue({
          limit: vi.fn().mockResolvedValue([]),
        }),
      }),
    }));

    const reqUpdate = {
      params: { id: 'tenant-owned-by-A' },
      body: { name: 'Hacked' },
      user: { userId: 'landlord-B' },
    } as unknown as Request;
    const resUpdate = makeRes();
    await updateTenantHandler(reqUpdate, resUpdate);
    expect(resUpdate.status).toHaveBeenCalledWith(404);

    const reqDelete = {
      params: { id: 'tenant-owned-by-A' },
      user: { userId: 'landlord-B' },
    } as unknown as Request;
    const resDelete = makeRes();
    await deleteTenantHandler(reqDelete, resDelete);
    expect(mockDb.delete).not.toHaveBeenCalled();
    expect(resDelete.status).toHaveBeenCalledWith(404);
  });

  it('getProfileHandler returns authenticated landlord profile and scoped counts', async () => {
    // 1. users select
    mockDb.select.mockImplementationOnce(() => ({
      from: vi.fn().mockReturnValue({
        where: vi.fn().mockReturnValue({
          limit: vi.fn().mockResolvedValue([
            { id: 'landlord-B', email: 'sanjay-main@mail.com', createdAt: new Date('2026-12-01T00:00:00Z') },
          ]),
        }),
      }),
    }));
    // 2. rooms select
    mockDb.select.mockImplementationOnce(() => ({
      from: vi.fn().mockReturnValue({
        where: vi.fn().mockResolvedValue([{ isOccupied: true }, { isOccupied: false }]),
      }),
    }));
    // 3. active tenants select
    mockDb.select.mockImplementationOnce(() => ({
      from: vi.fn().mockReturnValue({
        where: vi.fn().mockResolvedValue([{ id: 't1' }]),
      }),
    }));

    const req = { user: { userId: 'landlord-B', email: 'sanjay-main@mail.com' } } as unknown as Request;
    const res = makeRes();

    await getProfileHandler(req, res);

    expect(res.status).toHaveBeenCalledWith(200);
    expect(res.json).toHaveBeenCalledWith(
      expect.objectContaining({
        user: expect.objectContaining({
          id: 'landlord-B',
          email: 'sanjay-main@mail.com',
        }),
        stats: {
          totalRooms: 2,
          occupiedRooms: 1,
          activeTenants: 1,
        },
      })
    );
  });
});
